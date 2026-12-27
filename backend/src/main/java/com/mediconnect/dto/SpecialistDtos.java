package com.mediconnect.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class SpecialistDtos {

    private SpecialistDtos() {
    }

    public record Request(
            @NotBlank @Size(max = 120) String name,
            String description) {
    }

    public record Response(
            Long id,
            String name,
            String description,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }
}
