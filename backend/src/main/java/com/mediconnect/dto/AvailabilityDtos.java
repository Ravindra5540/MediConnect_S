package com.mediconnect.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import com.mediconnect.entity.enums.AvailabilityExceptionType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class AvailabilityDtos {

    private AvailabilityDtos() {
    }

    public record ScheduleRequest(
            @NotNull @Min(1) @Max(7) Integer dayOfWeek,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Positive @Max(65535) Integer slotDurationMinutes) {
    }

    public record ScheduleResponse(
            Long id,
            Long doctorId,
            Integer dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            Integer slotDurationMinutes,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record AvailableSlotResponse(LocalDateTime startAt, LocalDateTime endAt) {
    }

    public record StatusRequest(@NotNull Boolean active) {
    }

    public record ExceptionResponse(
            Long id,
            Long doctorId,
            LocalDate exceptionDate,
            AvailabilityExceptionType exceptionType,
            LocalTime startTime,
            LocalTime endTime,
            String reason,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record UnavailableDateRequest(
            @NotNull LocalDate exceptionDate,
            @Size(max = 500) String reason) {
    }

    public record CustomHoursRequest(
            @NotNull LocalDate exceptionDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Size(max = 500) String reason) {
    }
}
