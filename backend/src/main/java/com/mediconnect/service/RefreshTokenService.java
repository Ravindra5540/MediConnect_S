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

    public enum RotationStatus {
        ROTATED,
        INVALID,
        REPLAYED
    }

    public record RotationResult(Long userId, RotationStatus status) {
    }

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
        User user = userRepository.findByIdForUpdate(request.userId())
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

    @Transactional
    public RotationResult rotate(String rawToken, String replacementRawToken, Instant replacementExpiresAt) {
        Instant now = Instant.now(clock);
        if (!replacementExpiresAt.isAfter(now)) {
            throw new BusinessRuleException("A refresh token must expire in the future.");
        }

        String oldTokenHash = hashToken(rawToken);
        String replacementHash = hashToken(replacementRawToken);
        Optional<Long> existingUserId = refreshTokenRepository.findUserIdByTokenHash(oldTokenHash);
        if (existingUserId.isEmpty()) {
            return new RotationResult(null, RotationStatus.INVALID);
        }

        Long userId = existingUserId.get();
        Optional<User> lockedUser = userRepository.findByIdForUpdate(userId);
        if (lockedUser.isEmpty()) {
            return new RotationResult(null, RotationStatus.INVALID);
        }
        User user = lockedUser.get();
        RefreshToken token = refreshTokenRepository.findByTokenHashForUpdate(oldTokenHash)
                .orElse(null);
        if (token == null) {
            return new RotationResult(null, RotationStatus.INVALID);
        }
        if (token.getRevokedAt() != null) {
            revokeAllForLockedUser(userId, now);
            return new RotationResult(userId, RotationStatus.REPLAYED);
        }
        if (!token.getExpiresAt().isAfter(now)) {
            return new RotationResult(null, RotationStatus.INVALID);
        }
        if (!user.isActive()) {
            revokeAllForLockedUser(userId, now);
            return new RotationResult(null, RotationStatus.INVALID);
        }
        if (refreshTokenRepository.findByTokenHash(replacementHash).isPresent()) {
            throw new ConflictException("This refresh token has already been stored.");
        }

        token.setRevokedAt(now);
        refreshTokenRepository.save(token);
        RefreshToken replacement = new RefreshToken();
        replacement.setUser(user);
        replacement.setTokenHash(replacementHash);
        replacement.setExpiresAt(replacementExpiresAt);
        refreshTokenRepository.save(replacement);
        return new RotationResult(userId, RotationStatus.ROTATED);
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
        Long userId = refreshTokenRepository.findUserIdByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Refresh token", "provided token"));
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        RefreshToken token = refreshTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Refresh token", "provided token"));
        if (token.getRevokedAt() != null) {
            return false;
        }
        token.setRevokedAt(Instant.now(clock));
        refreshTokenRepository.save(token);
        return true;
    }

    @Transactional
    public boolean revokeIfPresent(String rawToken) {
        String tokenHash = hashToken(rawToken);
        Optional<Long> userId = refreshTokenRepository.findUserIdByTokenHash(tokenHash);
        if (userId.isEmpty()) {
            return false;
        }
        userRepository.findByIdForUpdate(userId.get())
                .orElseThrow(() -> new ResourceNotFoundException("User", userId.get()));
        return revokeAllForLockedUser(userId.get(), Instant.now(clock)) > 0;
    }

    @Transactional
    public int revokeAllForUser(Long userId) {
        userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        return revokeAllForLockedUser(userId, Instant.now(clock));
    }

    private int revokeAllForLockedUser(Long userId, Instant revokedAt) {
        return refreshTokenRepository.revokeAllForUser(userId, revokedAt);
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
