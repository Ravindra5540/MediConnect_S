package com.mediconnect.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.crypto.SecretKey;

import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.mockito.Mockito.when;

class JwtServiceTest {

    private static final String SECRET = "a-test-signing-key-with-at-least-32-bytes";

    @Test
    void issuesSignedJwtWithIdentityRoleAndConfiguredExpiration() {
        SecurityConfiguration configuration = new SecurityConfiguration();
        SecretKey key = configuration.jwtSecretKey(SECRET);
        JwtDecoder decoder = configuration.jwtDecoder(key);
        JwtService service = new JwtService(
                configuration.jwtEncoder(key),
                Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC),
                600);
        User user = user(42L, "doctor@example.com", UserRole.DOCTOR);

        Jwt decoded = decoder.decode(service.createAccessToken(user));

        assertEquals("42", decoded.getSubject());
        assertEquals("doctor@example.com", decoded.getClaimAsString("email"));
        assertEquals("DOCTOR", decoded.getClaimAsString("role"));
        assertEquals(Instant.parse("2026-12-31T00:10:00Z"), decoded.getExpiresAt());
    }

    @Test
    void rejectsExpiredTokensAndWeakSigningKeys() {
        SecurityConfiguration configuration = new SecurityConfiguration();
        SecretKey key = configuration.jwtSecretKey(SECRET);
        JwtService expiredTokenService = new JwtService(
                configuration.jwtEncoder(key),
                Clock.fixed(Instant.parse("2020-01-01T00:00:00Z"), ZoneOffset.UTC),
                60);
        User user = user(5L, "patient@example.com", UserRole.PATIENT);

        assertThrows(JwtException.class,
                () -> configuration.jwtDecoder(key).decode(expiredTokenService.createAccessToken(user)));
        SecretKey differentKey = configuration.jwtSecretKey("another-signing-key-with-at-least-32-bytes");
        assertThrows(JwtException.class,
                () -> configuration.jwtDecoder(differentKey).decode(expiredTokenService.createAccessToken(user)));
        assertThrows(IllegalStateException.class, () -> configuration.jwtSecretKey("too-short"));
    }

    private static User user(Long id, String email, UserRole role) {
        User user = Mockito.mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(email);
        when(user.getRole()).thenReturn(role);
        return user;
    }
}
