package com.mediconnect.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public final class RefreshTokenDtos {

    private RefreshTokenDtos() {
    }

    public record StoreRequest(
            @NotNull Long userId,
            @NotBlank String rawToken,
            @NotNull Instant expiresAt) {
    }

    public record Response(
            Long id,
            Long userId,
            Instant expiresAt,
            Instant revokedAt,
            Instant createdAt,
            boolean active) {
    }
}
