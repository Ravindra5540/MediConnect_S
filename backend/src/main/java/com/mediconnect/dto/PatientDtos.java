package com.mediconnect.dto;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class PatientDtos {

    private PatientDtos() {
    }

    public record ProfileRequest(
            @NotBlank @Size(max = 160) String fullName,
            @NotBlank @Size(max = 32) String phone,
            @Size(max = 32) String gender,
            LocalDate dateOfBirth,
            @Size(max = 500) String address) {
    }

    public record ProfileResponse(
            Long id,
            Long userId,
            String fullName,
            String phone,
            String gender,
            LocalDate dateOfBirth,
            String address,
            Instant createdAt,
            Instant updatedAt) {
    }
}
