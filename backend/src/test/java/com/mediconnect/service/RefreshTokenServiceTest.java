package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import java.util.HexFormat;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.dto.RefreshTokenDtos;
import com.mediconnect.entity.RefreshToken;
import com.mediconnect.entity.User;
import com.mediconnect.repository.RefreshTokenRepository;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-04T03:30:00Z"), ZoneId.of("Asia/Kolkata"));

    @Mock
    private RefreshTokenRepository tokenRepository;
    @Mock
    private UserRepository userRepository;

    @Test
    void storesOnlySha256HashAndReturnsNoTokenMaterial() {
        RefreshTokenService service = new RefreshTokenService(tokenRepository, userRepository, CLOCK);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.isActive()).thenReturn(true);
        when(user.getId()).thenReturn(6L);
        when(userRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(user));
        when(tokenRepository.findByTokenHash(any(String.class))).thenReturn(Optional.empty());
        when(tokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RefreshTokenDtos.Response response = service.store(
                new RefreshTokenDtos.StoreRequest(6L, "raw-refresh-token", CLOCK.instant().plusSeconds(600)));

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokenRepository).save(captor.capture());
        String storedHash = captor.getValue().getTokenHash();
        assertEquals(64, storedHash.length());
        assertFalse(storedHash.contains("raw-refresh-token"));
        assertFalse(java.util.Arrays.stream(response.getClass().getRecordComponents())
                .anyMatch(component -> component.getName().toLowerCase().contains("hash")
                        || component.getName().toLowerCase().contains("token")));
    }

    @Test
    void rejectsExpiredTokenBeforeStorage() {
        RefreshTokenService service = new RefreshTokenService(tokenRepository, userRepository, CLOCK);

        assertThrows(BusinessRuleException.class, () -> service.store(
                new RefreshTokenDtos.StoreRequest(6L, "raw-refresh-token", CLOCK.instant())));
        org.mockito.Mockito.verifyNoInteractions(tokenRepository);
    }

    @Test
    void validatesExpiryAndRevokesStoredRefreshTokenIdempotently() throws Exception {
        RefreshTokenService service = new RefreshTokenService(tokenRepository, userRepository, CLOCK);
        String rawToken = "generated-refresh-token";
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(6L);
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(hash);
        token.setExpiresAt(CLOCK.instant().plusSeconds(600));
        when(tokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hash, CLOCK.instant()))
                .thenReturn(Optional.of(token));
        when(tokenRepository.findUserIdByTokenHash(hash)).thenReturn(Optional.of(6L));
        when(userRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(user));
        when(tokenRepository.revokeAllForUser(6L, CLOCK.instant())).thenReturn(1).thenReturn(0);

        assertTrue(service.validateRawToken(rawToken).orElseThrow().active());
        assertTrue(service.revokeIfPresent(rawToken));
        when(tokenRepository.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(hash, CLOCK.instant()))
                .thenReturn(Optional.empty());
        assertFalse(service.revokeIfPresent(rawToken));
        assertFalse(service.validateRawToken(rawToken).isPresent());
    }

    @Test
    void rotationConsumesOldTokenAndStoresOnlyReplacementHash() throws Exception {
        RefreshTokenService service = new RefreshTokenService(tokenRepository, userRepository, CLOCK);
        String oldRawToken = "prior-refresh-token";
        String newRawToken = "replacement-refresh-token";
        String oldHash = hash(oldRawToken);
        String newHash = hash(newRawToken);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.isActive()).thenReturn(true);
        RefreshToken oldToken = new RefreshToken();
        oldToken.setUser(user);
        oldToken.setTokenHash(oldHash);
        oldToken.setExpiresAt(CLOCK.instant().plusSeconds(600));
        when(tokenRepository.findUserIdByTokenHash(oldHash)).thenReturn(Optional.of(6L));
        when(userRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(user));
        when(tokenRepository.findByTokenHashForUpdate(oldHash)).thenReturn(Optional.of(oldToken));
        when(tokenRepository.findByTokenHash(newHash)).thenReturn(Optional.empty());
        when(tokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RefreshTokenService.RotationResult result = service.rotate(
                oldRawToken, newRawToken, CLOCK.instant().plusSeconds(900));

        assertEquals(RefreshTokenService.RotationStatus.ROTATED, result.status());
        assertEquals(CLOCK.instant(), oldToken.getRevokedAt());
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokenRepository, org.mockito.Mockito.times(2)).save(captor.capture());
        RefreshToken replacement = captor.getAllValues().get(1);
        assertEquals(newHash, replacement.getTokenHash());
        assertFalse(replacement.getTokenHash().contains(newRawToken));
    }

    @Test
    void replayRevokesAllActiveRefreshTokensForTheAccount() throws Exception {
        RefreshTokenService service = new RefreshTokenService(tokenRepository, userRepository, CLOCK);
        String rawToken = "already-used-refresh-token";
        String hash = hash(rawToken);
        User user = org.mockito.Mockito.mock(User.class);
        RefreshToken usedToken = new RefreshToken();
        usedToken.setUser(user);
        usedToken.setTokenHash(hash);
        usedToken.setExpiresAt(CLOCK.instant().plusSeconds(600));
        usedToken.setRevokedAt(CLOCK.instant().minusSeconds(1));
        when(tokenRepository.findUserIdByTokenHash(hash)).thenReturn(Optional.of(6L));
        when(userRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(user));
        when(tokenRepository.findByTokenHashForUpdate(hash)).thenReturn(Optional.of(usedToken));
        when(tokenRepository.revokeAllForUser(6L, CLOCK.instant())).thenReturn(2);

        RefreshTokenService.RotationResult result = service.rotate(
                rawToken, "next-refresh-token", CLOCK.instant().plusSeconds(900));

        assertEquals(RefreshTokenService.RotationStatus.REPLAYED, result.status());
        verify(tokenRepository).revokeAllForUser(6L, CLOCK.instant());
    }

    private static String hash(String token) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
    }
}
