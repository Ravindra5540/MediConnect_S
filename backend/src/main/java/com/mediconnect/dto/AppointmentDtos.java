package com.mediconnect.dto;

import java.time.Instant;
import java.time.LocalDateTime;

import com.mediconnect.entity.enums.AppointmentStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AppointmentDtos {

    private AppointmentDtos() {
    }

    public record BookRequest(
            @NotNull Long doctorId,
            @NotNull LocalDateTime startAt,
            @NotNull LocalDateTime endAt,
            @NotBlank @Size(max = 1000) String reasonForVisit,
            String patientNotes) {
    }

    public record Response(
            Long id,
            Long patientProfileId,
            Long patientUserId,
            Long doctorProfileId,
            Long doctorUserId,
            LocalDateTime startAt,
            LocalDateTime endAt,
            AppointmentStatus status,
            String reasonForVisit,
            String patientNotes,
            String rejectionReason,
            String cancellationReason,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record PatientSummary(Long profileId, String fullName, String phone) {
    }

    public record DoctorViewResponse(Response appointment, PatientSummary patient) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 1000) String reason) {
    }
}
