package com.mediconnect.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.AuthDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.dto.RefreshTokenDtos;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;
import com.mediconnect.security.JwtService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ResponseStatusException;

@Service
@Validated
@Transactional(readOnly = true)
public class AuthenticationService {

    private final UserRepository userRepository;
    private final PatientService patientService;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;
    private final CurrentUserService currentUserService;
    private final Clock clock;
    private final long refreshTokenTtlSeconds;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthenticationService(
            UserRepository userRepository,
            PatientService patientService,
            PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokenService,
            JwtService jwtService,
            CurrentUserService currentUserService,
            Clock clock,
            @Value("${security.jwt.refresh-token-ttl-seconds:2592000}") long refreshTokenTtlSeconds) {
        if (refreshTokenTtlSeconds <= 0) {
            throw new IllegalArgumentException("The refresh-token lifetime must be positive.");
        }
        this.userRepository = userRepository;
        this.patientService = patientService;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.jwtService = jwtService;
        this.currentUserService = currentUserService;
        this.clock = clock;
        this.refreshTokenTtlSeconds = refreshTokenTtlSeconds;
    }

    @Transactional
    public AuthDtos.TokenResponse registerPatient(@Valid AuthDtos.PatientRegistrationRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("A user with this email already exists.");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds the supported length.");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.PATIENT);
        user.setActive(true);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("A user with this email already exists.");
        }

        PatientDtos.ProfileRequest profile = request.profile();
        patientService.createProfileForRegistration(user, profile);
        return createTokenResponse(user);
    }

    @Transactional
    public AuthDtos.TokenResponse login(@Valid AuthDtos.LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmail(email)
                .orElseThrow(AuthenticationService::invalidCredentials);
        if (!user.isActive()
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        return createTokenResponse(user);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AuthDtos.AccessTokenResponse refresh(@Valid AuthDtos.RefreshRequest request) {
        String replacementToken = createRawRefreshToken();
        Instant replacementExpiresAt = Instant.now(clock).plusSeconds(refreshTokenTtlSeconds);
        RefreshTokenService.RotationResult rotation = refreshTokenService.rotate(
                request.refreshToken(), replacementToken, replacementExpiresAt);
        if (rotation.status() != RefreshTokenService.RotationStatus.ROTATED) {
            throw invalidRefreshToken();
        }

        User user = userRepository.findById(rotation.userId())
                .filter(User::isActive)
                .orElseThrow(AuthenticationService::invalidRefreshToken);
        return new AuthDtos.AccessTokenResponse(
                jwtService.createAccessToken(user),
                replacementToken,
                "Bearer",
                jwtService.getAccessTokenTtlSeconds());
    }

    @Transactional
    public void logout(@Valid AuthDtos.LogoutRequest request) {
        refreshTokenService.revokeIfPresent(request.refreshToken());
    }

    @Transactional
    public void changePatientPassword(@Valid AuthDtos.ChangePasswordRequest request) {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new AccessDeniedException("Password changes through this endpoint are restricted to patients.");
        }
        User user = userRepository.findByIdForUpdate(currentUser.userId())
                .filter(User::isActive)
                .orElseThrow(AuthenticationService::invalidCredentials);
        if (request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password exceeds the supported length.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new password must be different.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.saveAndFlush(user);
        refreshTokenService.revokeAllForUser(user.getId());
    }

    private AuthDtos.TokenResponse createTokenResponse(@NotNull User user) {
        String rawRefreshToken = createRawRefreshToken();
        Instant expiresAt = Instant.now(clock).plusSeconds(refreshTokenTtlSeconds);
        refreshTokenService.store(new RefreshTokenDtos.StoreRequest(user.getId(), rawRefreshToken, expiresAt));
        return new AuthDtos.TokenResponse(
                jwtService.createAccessToken(user),
                rawRefreshToken,
                "Bearer",
                jwtService.getAccessTokenTtlSeconds(),
                new UserDtos.Response(
                        user.getId(),
                        user.getEmail(),
                        user.getRole(),
                        user.isActive(),
                        user.getCreatedAt(),
                        user.getUpdatedAt()));
    }

    private String createRawRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
    }

    private static ResponseStatusException invalidRefreshToken() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired refresh token.");
    }
}
