package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import com.mediconnect.dto.AuthDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.dto.RefreshTokenDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;
import com.mediconnect.security.JwtService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthenticationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UserRepository userRepository;
    @Mock
    private PatientService patientService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private JwtService jwtService;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void registrationCreatesOnlyPatientWithBcryptAndStoredRefreshToken() {
        AuthenticationService service = service();
        when(userRepository.existsByEmail("person@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", 7L);
            return saved;
        });
        when(jwtService.createAccessToken(any(User.class))).thenReturn("access-token");
        when(jwtService.getAccessTokenTtlSeconds()).thenReturn(900L);

        AuthDtos.TokenResponse response = service.registerPatient(registration());

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        User user = userCaptor.getValue();
        assertEquals("person@example.com", user.getEmail());
        assertEquals(UserRole.PATIENT, user.getRole());
        assertNotEquals("correct-horse-battery-staple", user.getPasswordHash());
        org.junit.jupiter.api.Assertions.assertTrue(
                passwordEncoder.matches("correct-horse-battery-staple", user.getPasswordHash()));
        verify(patientService).createProfileForRegistration(user,
                new PatientDtos.ProfileRequest("Patient Name", "555-0101", null, null, null));

        ArgumentCaptor<RefreshTokenDtos.StoreRequest> tokenCaptor =
                ArgumentCaptor.forClass(RefreshTokenDtos.StoreRequest.class);
        verify(refreshTokenService).store(tokenCaptor.capture());
        assertEquals(response.refreshToken(), tokenCaptor.getValue().rawToken());
        assertEquals("access-token", response.accessToken());
        assertEquals(UserRole.PATIENT, response.user().role());
    }

    @Test
    void loginAcceptsExistingRolesAndRejectsBadCredentialsUniformly() {
        AuthenticationService service = service();
        User doctor = new User();
        doctor.setEmail("doctor@example.com");
        doctor.setPasswordHash(passwordEncoder.encode("doctor-password"));
        doctor.setRole(UserRole.DOCTOR);
        when(userRepository.findByEmail("doctor@example.com")).thenReturn(Optional.of(doctor));
        when(jwtService.createAccessToken(doctor)).thenReturn("access-token");
        when(jwtService.getAccessTokenTtlSeconds()).thenReturn(900L);

        AuthDtos.TokenResponse response = service.login(
                new AuthDtos.LoginRequest(" DOCTOR@Example.com ", "doctor-password"));
        assertEquals(UserRole.DOCTOR, response.user().role());

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> service.login(new AuthDtos.LoginRequest("doctor@example.com", "wrong-password")));
        assertEquals(HttpStatus.UNAUTHORIZED, failure.getStatusCode());
        assertEquals("Invalid email or password.", failure.getReason());
    }

    @Test
    void refreshIssuesOnlyAnAccessTokenAndLogoutRevokesItsRefreshToken() {
        AuthenticationService service = service();
        User patient = new User();
        patient.setEmail("patient@example.com");
        patient.setRole(UserRole.PATIENT);
        patient.setActive(true);
        when(refreshTokenService.rotate(
                org.mockito.ArgumentMatchers.eq("valid-refresh"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(Instant.class)))
                .thenAnswer(invocation -> new RefreshTokenService.RotationResult(
                        8L, RefreshTokenService.RotationStatus.ROTATED));
        when(userRepository.findById(8L)).thenReturn(Optional.of(patient));
        when(jwtService.createAccessToken(patient)).thenReturn("new-access");
        when(jwtService.getAccessTokenTtlSeconds()).thenReturn(900L);

        AuthDtos.AccessTokenResponse refreshed =
                service.refresh(new AuthDtos.RefreshRequest("valid-refresh"));
        assertEquals("new-access", refreshed.accessToken());
        org.junit.jupiter.api.Assertions.assertNotEquals("valid-refresh", refreshed.refreshToken());
        assertEquals("Bearer", refreshed.tokenType());
        when(refreshTokenService.rotate(
                org.mockito.ArgumentMatchers.eq("revoked-refresh"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(Instant.class)))
                .thenReturn(new RefreshTokenService.RotationResult(
                        null, RefreshTokenService.RotationStatus.REPLAYED));
        assertThrows(ResponseStatusException.class,
                () -> service.refresh(new AuthDtos.RefreshRequest("revoked-refresh")));

        service.logout(new AuthDtos.LogoutRequest("valid-refresh"));
        verify(refreshTokenService).revokeIfPresent("valid-refresh");
    }

    @Test
    void patientPasswordChangeHashesNewPasswordAndRevokesRefreshSessions() {
        AuthenticationService service = service();
        User patient = new User();
        patient.setEmail("patient@example.com");
        patient.setRole(UserRole.PATIENT);
        patient.setPasswordHash(passwordEncoder.encode("old-correct-password"));
        org.springframework.test.util.ReflectionTestUtils.setField(patient, "id", 45L);
        when(userRepository.findByIdForUpdate(45L)).thenReturn(Optional.of(patient));
        authenticatePatient(45L);

        service.changePatientPassword(new AuthDtos.ChangePasswordRequest(
                "old-correct-password", "new-correct-password"));

        org.junit.jupiter.api.Assertions.assertTrue(
                passwordEncoder.matches("new-correct-password", patient.getPasswordHash()));
        verify(userRepository).saveAndFlush(patient);
        verify(refreshTokenService).revokeAllForUser(45L);
    }

    @Test
    void passwordChangeRejectsWrongCurrentPasswordWithoutRevokingSessions() {
        AuthenticationService service = service();
        User patient = new User();
        patient.setRole(UserRole.PATIENT);
        patient.setPasswordHash(passwordEncoder.encode("old-correct-password"));
        when(userRepository.findByIdForUpdate(45L)).thenReturn(Optional.of(patient));
        authenticatePatient(45L);

        assertThrows(ResponseStatusException.class, () -> service.changePatientPassword(
                new AuthDtos.ChangePasswordRequest("wrong-password", "new-correct-password")));
        org.mockito.Mockito.verify(refreshTokenService, org.mockito.Mockito.never())
                .revokeAllForUser(any());
    }

    private AuthenticationService service() {
        return new AuthenticationService(
                userRepository,
                patientService,
                passwordEncoder,
                refreshTokenService,
                jwtService,
                new CurrentUserService(),
                CLOCK,
                86_400L);
    }

    private static void authenticatePatient(Long userId) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, "patient@example.com", UserRole.PATIENT),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_PATIENT")));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private static AuthDtos.PatientRegistrationRequest registration() {
        return new AuthDtos.PatientRegistrationRequest(
                " PERSON@Example.com ",
                "correct-horse-battery-staple",
                new PatientDtos.ProfileRequest("Patient Name", "555-0101", null, null, null));
    }
}
