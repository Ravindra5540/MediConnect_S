package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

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
        when(userRepository.findById(6L)).thenReturn(Optional.of(user));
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
}
