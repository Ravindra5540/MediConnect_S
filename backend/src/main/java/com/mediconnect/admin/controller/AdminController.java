package com.mediconnect.admin.controller;

import java.time.LocalDateTime;

import com.mediconnect.dto.AdminDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.service.AdminService;
import com.mediconnect.service.NotificationService;

import jakarta.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final NotificationService notificationService;

    public AdminController(AdminService adminService, NotificationService notificationService) {
        this.adminService = adminService;
        this.notificationService = notificationService;
    }

    @GetMapping("/notifications")
    public Page<NotificationDtos.Response> getNotifications(Pageable pageable) {
        return notificationService.getCurrentNotifications(pageable);
    }

    @GetMapping("/notifications/unread")
    public Page<NotificationDtos.Response> getUnreadNotifications(Pageable pageable) {
        return notificationService.getCurrentUnreadNotifications(pageable);
    }

    @PatchMapping("/notifications/{notificationId}/read")
    public NotificationDtos.Response markNotificationAsRead(@PathVariable Long notificationId) {
        return notificationService.markCurrentNotificationAsRead(notificationId);
    }

    @PatchMapping("/notifications/read-all")
    public NotificationDtos.MarkAllReadResponse markAllNotificationsAsRead() {
        return new NotificationDtos.MarkAllReadResponse(
                notificationService.markCurrentNotificationsAsRead());
    }

    @GetMapping("/dashboard")
    public AdminDtos.DashboardResponse getDashboard() {
        return adminService.getDashboard();
    }

    @PostMapping("/doctors")
    public ResponseEntity<AdminDtos.DoctorResponse> createDoctor(
            @Valid @RequestBody AdminDtos.CreateDoctorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createDoctor(request));
    }

    @GetMapping("/doctors")
    public Page<AdminDtos.DoctorResponse> getDoctors(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Long specialistId,
            Pageable pageable) {
        return adminService.getDoctors(name, specialistId, pageable);
    }

    @GetMapping("/doctors/{doctorProfileId}")
    public AdminDtos.DoctorResponse getDoctor(@PathVariable Long doctorProfileId) {
        return adminService.getDoctor(doctorProfileId);
    }

    @PutMapping("/doctors/{doctorProfileId}")
    public AdminDtos.DoctorResponse updateDoctor(
            @PathVariable Long doctorProfileId,
            @Valid @RequestBody AdminDtos.UpdateDoctorRequest request) {
        return adminService.updateDoctor(doctorProfileId, request);
    }

    @PatchMapping("/doctors/{doctorProfileId}/account-status")
    public AdminDtos.DoctorResponse setDoctorActive(
            @PathVariable Long doctorProfileId,
            @Valid @RequestBody AdminDtos.AccountStatusRequest request) {
        return adminService.setDoctorActive(doctorProfileId, request);
    }

    @GetMapping("/patients")
    public Page<AdminDtos.PatientResponse> getPatients(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String email,
            Pageable pageable) {
        return adminService.getPatients(name, email, pageable);
    }

    @PatchMapping("/patients/{patientProfileId}/account-status")
    public AdminDtos.PatientResponse setPatientActive(
            @PathVariable Long patientProfileId,
            @Valid @RequestBody AdminDtos.AccountStatusRequest request) {
        return adminService.setPatientActive(patientProfileId, request);
    }

    @GetMapping("/patients/{patientProfileId}")
    public AdminDtos.PatientResponse getPatient(@PathVariable Long patientProfileId) {
        return adminService.getPatient(patientProfileId);
    }

    @GetMapping("/patients/{patientProfileId}/appointments")
    public Page<AdminDtos.AppointmentResponse> getPatientAppointments(
            @PathVariable Long patientProfileId, Pageable pageable) {
        return adminService.getPatientAppointments(patientProfileId, pageable);
    }

    @PutMapping("/patients/{patientProfileId}")
    public AdminDtos.PatientResponse updatePatient(
            @PathVariable Long patientProfileId,
            @Valid @RequestBody AdminDtos.UpdatePatientRequest request) {
        return adminService.updatePatient(patientProfileId, request);
    }

    @PostMapping("/specialists")
    public ResponseEntity<SpecialistDtos.Response> createSpecialist(
            @Valid @RequestBody SpecialistDtos.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createSpecialist(request));
    }

    @GetMapping("/specialists")
    public Page<SpecialistDtos.Response> getSpecialists(Pageable pageable) {
        return adminService.getSpecialists(pageable);
    }

    @GetMapping("/specialists/{specialistId}")
    public SpecialistDtos.Response getSpecialist(@PathVariable Long specialistId) {
        return adminService.getSpecialist(specialistId);
    }

    @PutMapping("/specialists/{specialistId}")
    public SpecialistDtos.Response updateSpecialist(
            @PathVariable Long specialistId,
            @Valid @RequestBody SpecialistDtos.Request request) {
        return adminService.updateSpecialist(specialistId, request);
    }

    @PatchMapping("/specialists/{specialistId}/status")
    public SpecialistDtos.Response setSpecialistActive(
            @PathVariable Long specialistId,
            @Valid @RequestBody AdminDtos.AccountStatusRequest request) {
        return adminService.setSpecialistActive(specialistId, request);
    }

    @GetMapping("/specialists/{specialistId}/doctors")
    public Page<AdminDtos.DoctorResponse> getDoctorsBySpecialist(
            @PathVariable Long specialistId, Pageable pageable) {
        return adminService.getDoctorsBySpecialist(specialistId, pageable);
    }

    @DeleteMapping("/specialists/{specialistId}")
    public ResponseEntity<Void> deleteSpecialist(@PathVariable Long specialistId) {
        adminService.deleteSpecialist(specialistId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/appointments")
    public Page<AdminDtos.AppointmentResponse> getAppointments(
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long patientId,
            Pageable pageable) {
        return adminService.getAppointments(status, from, to, doctorId, patientId, pageable);
    }

    @GetMapping("/appointments/{appointmentId}")
    public AdminDtos.AppointmentResponse getAppointment(@PathVariable Long appointmentId) {
        return adminService.getAppointment(appointmentId);
    }
}
