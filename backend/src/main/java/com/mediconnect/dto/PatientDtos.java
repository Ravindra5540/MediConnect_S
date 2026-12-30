package com.mediconnect.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.mediconnect.entity.enums.AppointmentStatus;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

public final class PatientDtos {

    private PatientDtos() {
    }

    public record ProfileRequest(
            @NotBlank @Size(max = 160) String fullName,
            @NotBlank @Size(max = 32) String phone,
            @Size(max = 32) String gender,
            @Past LocalDate dateOfBirth,
            @Size(max = 500) String address) {
    }

    public record ProfileResponse(
            Long id,
            Long userId,
            String email,
            String fullName,
            String phone,
            String gender,
            LocalDate dateOfBirth,
            String address,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record SpecialistSummary(
            Long id,
            String name,
            String description,
            long availableDoctorCount) {
    }

    public record DoctorDiscoveryResponse(
            DoctorDtos.ProfileResponse doctor,
            List<AvailabilityDtos.ScheduleResponse> weeklyAvailability) {
    }

    public record AppointmentDoctorSummary(
            Long profileId,
            String fullName,
            String qualification,
            String specialistName,
            BigDecimal consultationFee,
            String profileImageUrl) {
    }

    public record AppointmentResponse(
            Long id,
            AppointmentDoctorSummary doctor,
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

    public record DashboardResponse(
            String welcomeMessage,
            boolean canBookAppointments,
            AppointmentResponse upcomingAppointment,
            long pendingAppointments,
            long confirmedAppointments,
            long completedAppointments,
            List<AppointmentResponse> recentAppointments) {
    }

    public record InstructionResponse(
            Long id,
            Long appointmentId,
            String instructionText,
            Instant createdAt,
            Instant updatedAt) {
    }
}
