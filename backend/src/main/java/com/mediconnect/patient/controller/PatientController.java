package com.mediconnect.patient.controller;

import java.time.LocalDate;
import java.util.List;

import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.AuthDtos;
import com.mediconnect.dto.AvailabilityDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.service.AppointmentService;
import com.mediconnect.service.AuthenticationService;
import com.mediconnect.service.DoctorAvailabilityService;
import com.mediconnect.service.DoctorInstructionService;
import com.mediconnect.service.NotificationService;
import com.mediconnect.service.PatientService;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/patient")
public class PatientController {

    private final PatientService patientService;
    private final AppointmentService appointmentService;
    private final DoctorAvailabilityService availabilityService;
    private final DoctorInstructionService instructionService;
    private final NotificationService notificationService;
    private final AuthenticationService authenticationService;

    public PatientController(
            PatientService patientService,
            AppointmentService appointmentService,
            DoctorAvailabilityService availabilityService,
            DoctorInstructionService instructionService,
            NotificationService notificationService,
            AuthenticationService authenticationService) {
        this.patientService = patientService;
        this.appointmentService = appointmentService;
        this.availabilityService = availabilityService;
        this.instructionService = instructionService;
        this.notificationService = notificationService;
        this.authenticationService = authenticationService;
    }

    @GetMapping("/profile")
    public PatientDtos.ProfileResponse getProfile() {
        return patientService.getCurrentProfile();
    }

    @PutMapping("/profile")
    public PatientDtos.ProfileResponse updateProfile(
            @Valid @RequestBody PatientDtos.ProfileRequest request) {
        return patientService.updateCurrentProfile(request);
    }

    @PutMapping("/password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        authenticationService.changePatientPassword(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/dashboard")
    public PatientDtos.DashboardResponse getDashboard() {
        return appointmentService.getPatientDashboard();
    }

    @GetMapping("/specialists")
    public Page<PatientDtos.SpecialistSummary> getSpecialists(Pageable pageable) {
        return patientService.getAvailableSpecialists(pageable);
    }

    @GetMapping("/specialists/{specialistId}/doctors")
    public Page<PatientDtos.DoctorDiscoveryResponse> getDoctorsBySpecialist(
            @PathVariable Long specialistId, Pageable pageable) {
        return patientService.getAvailableDoctors(specialistId, pageable);
    }

    @GetMapping("/doctors/{doctorId}/slots")
    public List<AvailabilityDtos.AvailableSlotResponse> getAvailableSlots(
            @PathVariable Long doctorId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return availabilityService.getAvailableSlotsForPatients(doctorId, date);
    }

    @PostMapping("/appointments")
    public ResponseEntity<PatientDtos.AppointmentResponse> bookAppointment(
            @Valid @RequestBody AppointmentDtos.BookRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(appointmentService.bookForCurrentPatient(request));
    }

    @GetMapping("/appointments")
    public Page<PatientDtos.AppointmentResponse> getAppointments(
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Pageable pageable) {
        return appointmentService.getCurrentPatientAppointments(status, from, to, pageable);
    }

    @GetMapping("/appointments/upcoming")
    public Page<PatientDtos.AppointmentResponse> getUpcomingAppointments(Pageable pageable) {
        return appointmentService.getCurrentPatientUpcomingAppointments(pageable);
    }

    @GetMapping("/appointments/{appointmentId}")
    public PatientDtos.AppointmentResponse getAppointment(@PathVariable Long appointmentId) {
        return appointmentService.getCurrentPatientAppointment(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/cancel")
    public PatientDtos.AppointmentResponse cancelAppointment(
            @PathVariable Long appointmentId,
            @Valid @RequestBody AppointmentDtos.ReasonRequest request) {
        return appointmentService.cancelForCurrentPatient(appointmentId, request.reason());
    }

    @GetMapping("/appointments/{appointmentId}/instruction")
    public PatientDtos.InstructionResponse getAppointmentInstruction(
            @PathVariable Long appointmentId) {
        return instructionService.getForCurrentPatient(appointmentId);
    }

    @GetMapping("/notifications")
    public Page<NotificationDtos.Response> getNotifications(Pageable pageable) {
        return notificationService.getCurrentPatientNotifications(pageable);
    }

    @GetMapping("/notifications/unread")
    public Page<NotificationDtos.Response> getUnreadNotifications(Pageable pageable) {
        return notificationService.getCurrentPatientUnreadNotifications(pageable);
    }

    @PatchMapping("/notifications/{notificationId}/read")
    public NotificationDtos.Response markNotificationAsRead(@PathVariable Long notificationId) {
        return notificationService.markCurrentPatientNotificationAsRead(notificationId);
    }

    @PatchMapping("/notifications/read-all")
    public NotificationDtos.MarkAllReadResponse markAllNotificationsAsRead() {
        return new NotificationDtos.MarkAllReadResponse(
                notificationService.markCurrentPatientNotificationsAsRead());
    }
}
