package com.mediconnect.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;

public final class DoctorInstructionDtos {

    private DoctorInstructionDtos() {
    }

    public record Request(@NotBlank String instructionText) {
    }

    public record Response(
            Long id,
            Long appointmentId,
            String instructionText,
            Long createdByUserId,
            Instant createdAt,
            Instant updatedAt) {
    }
}
