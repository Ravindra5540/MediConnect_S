package com.mediconnect.dto;

import java.time.Instant;

import com.mediconnect.entity.enums.UserRole;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class UserDtos {

    private UserDtos() {
    }

    public record UpdateRequest(
            @NotBlank @Email @Size(max = 254) String email) {
    }

    public record Response(
            Long id,
            String email,
            UserRole role,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }
}
