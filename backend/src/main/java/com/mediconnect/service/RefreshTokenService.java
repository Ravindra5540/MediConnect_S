package com.mediconnect.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.RefreshTokenDtos;
import com.mediconnect.entity.RefreshToken;
import com.mediconnect.entity.User;
import com.mediconnect.repository.RefreshTokenRepository;
import com.mediconnect.repository.UserRepository;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public RefreshTokenService(
            RefreshTokenRepository refreshTokenRepository,
            UserRepository userRepository,
            Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public RefreshTokenDtos.Response store(@Valid RefreshTokenDtos.StoreRequest request) {
        Instant now = Instant.now(clock);
        if (!request.expiresAt().isAfter(now)) {
            throw new BusinessRuleException("A refresh token must expire in the future.");
        }
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.userId()));
        if (!user.isActive()) {
            throw new BusinessRuleException("Cannot store a refresh token for an inactive user.");
        }

        String tokenHash = hashToken(request.rawToken());
        if (refreshTokenRepository.findByTokenHash(tokenHash).isPresent()) {
            throw new ConflictException("This refresh token has already been stored.");
        }

        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(tokenHash);
        token.setExpiresAt(request.expiresAt());
        return toResponse(refreshTokenRepository.save(token), now);
    }

    public Optional<RefreshTokenDtos.Response> findByHash(String tokenHash) {
        Instant now = Instant.now(clock);
        return refreshTokenRepository.findByTokenHash(tokenHash)
                .map(token -> toResponse(token, now));
    }

    public Optional<RefreshTokenDtos.Response> validateRawToken(String rawToken) {
        Instant now = Instant.now(clock);
        return refreshTokenRepository
                .findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hashToken(rawToken), now)
                .map(token -> toResponse(token, now));
    }

    @Transactional
    public boolean revoke(String rawToken) {
        String tokenHash = hashToken(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Refresh token", "provided token"));
        if (token.getRevokedAt() != null) {
            return false;
        }
        token.setRevokedAt(Instant.now(clock));
        refreshTokenRepository.save(token);
        return true;
    }

    @Transactional
    public int revokeAllForUser(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User", userId);
        }
        return refreshTokenRepository.revokeAllForUser(userId, Instant.now(clock));
    }

    private static String hashToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException("A non-empty raw refresh token is required.");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available in this Java runtime.", exception);
        }
    }

    private static RefreshTokenDtos.Response toResponse(RefreshToken token, Instant now) {
        return new RefreshTokenDtos.Response(
                token.getId(),
                token.getUser().getId(),
                token.getExpiresAt(),
                token.getRevokedAt(),
                token.getCreatedAt(),
                token.getRevokedAt() == null && token.getExpiresAt().isAfter(now));
    }
}
