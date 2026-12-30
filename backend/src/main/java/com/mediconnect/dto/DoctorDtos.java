package com.mediconnect.dto;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class DoctorDtos {

    private DoctorDtos() {
    }

    public record CreateProfileRequest(
            Long specialistId,
            @NotBlank @Size(max = 160) String fullName,
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @Size(max = 255) String qualification,
            @PositiveOrZero @Max(65535) Integer experienceYears,
            @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal consultationFee,
            String bio,
            @Size(max = 2048) String profileImageUrl) {
    }

    public record UpdateProfileRequest(
            Long specialistId,
            @NotBlank @Size(max = 160) String fullName,
            @NotBlank @Size(max = 32) String phone,
            @NotBlank @Size(max = 255) String qualification,
            @PositiveOrZero @Max(65535) Integer experienceYears,
            @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal consultationFee,
            String bio,
            @Size(max = 2048) String profileImageUrl) {
    }

    public record ProfileResponse(
            Long id,
            Long userId,
            Long specialistId,
            String specialistName,
            String fullName,
            String phone,
            String qualification,
            Integer experienceYears,
            BigDecimal consultationFee,
            String bio,
            String profileImageUrl,
            boolean acceptingAppointments,
            Instant createdAt,
            Instant updatedAt) {
    }
}
