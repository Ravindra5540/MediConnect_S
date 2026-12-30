package com.mediconnect.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.mediconnect.entity.enums.AppointmentStatus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record DashboardResponse(
            long totalDoctors,
            long totalPatients,
            long totalSpecialists,
            long totalAppointments,
            List<AppointmentStatusCount> appointmentsByStatus,
            List<RecentAppointmentResponse> recentAppointments) {
    }

    public record AppointmentStatusCount(AppointmentStatus status, long count) {
    }

    public record RecentAppointmentResponse(
            Long appointmentId,
            String patientName,
            String doctorName,
            String specialistName,
            LocalDateTime startAt,
            LocalDateTime endAt,
            AppointmentStatus status) {
    }

    public record CreateDoctorRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String password,
            @NotNull @Valid DoctorDtos.CreateProfileRequest profile) {
    }

    public record UpdateDoctorRequest(
            @NotNull @Valid UserDtos.UpdateRequest account,
            @NotNull @Valid DoctorDtos.UpdateProfileRequest profile) {
    }

    public record UpdatePatientRequest(
            @NotNull @Valid UserDtos.UpdateRequest account,
            @NotNull @Valid PatientDtos.ProfileRequest profile) {
    }

    public record AccountStatusRequest(@NotNull Boolean active) {
    }

    public record DoctorResponse(UserDtos.Response account, DoctorDtos.ProfileResponse profile) {
    }

    public record PatientResponse(UserDtos.Response account, PatientDtos.ProfileResponse profile) {
    }

    public record PatientSummary(
            Long profileId,
            Long userId,
            String email,
            String fullName,
            String phone) {
    }

    public record DoctorSummary(
            Long profileId,
            Long userId,
            String email,
            String fullName,
            String qualification,
            Long specialistId,
            String specialistName) {
    }

    public record AppointmentResponse(
            AppointmentDtos.Response appointment,
            PatientSummary patient,
            DoctorSummary doctor) {
    }

}
