package com.mediconnect.doctor.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.AvailabilityDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.DoctorInstructionDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.service.AppointmentService;
import com.mediconnect.service.DoctorAvailabilityService;
import com.mediconnect.service.DoctorInstructionService;
import com.mediconnect.service.DoctorService;
import com.mediconnect.service.NotificationService;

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
@RequestMapping("/api/doctor")
public class DoctorController {

    private final DoctorService doctorService;
    private final DoctorAvailabilityService availabilityService;
    private final AppointmentService appointmentService;
    private final DoctorInstructionService instructionService;
    private final NotificationService notificationService;

    public DoctorController(
            DoctorService doctorService,
            DoctorAvailabilityService availabilityService,
            AppointmentService appointmentService,
            DoctorInstructionService instructionService,
            NotificationService notificationService) {
        this.doctorService = doctorService;
        this.availabilityService = availabilityService;
        this.appointmentService = appointmentService;
        this.instructionService = instructionService;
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
    public DoctorDtos.DashboardResponse getDashboard() {
        return appointmentService.getDoctorDashboard();
    }

    @GetMapping("/profile")
    public DoctorDtos.ProfileResponse getProfile() {
        return doctorService.getCurrentProfile();
    }

    @PutMapping("/profile")
    public DoctorDtos.ProfileResponse updateProfile(
            @Valid @RequestBody DoctorDtos.SelfUpdateProfileRequest request) {
        return doctorService.updateCurrentProfile(request);
    }

    @GetMapping("/availability")
    public List<AvailabilityDtos.ScheduleResponse> getAvailability(
            @RequestParam(required = false) Integer dayOfWeek) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return dayOfWeek == null
                ? availabilityService.getDoctorAvailability(doctorId)
                : availabilityService.getAvailabilityByWeekday(doctorId, dayOfWeek);
    }

    @PostMapping("/availability")
    public ResponseEntity<AvailabilityDtos.ScheduleResponse> createAvailability(
            @Valid @RequestBody AvailabilityDtos.ScheduleRequest request) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(availabilityService.createWeeklyAvailability(doctorId, request));
    }

    @PutMapping("/availability/{availabilityId}")
    public AvailabilityDtos.ScheduleResponse updateAvailability(
            @PathVariable Long availabilityId,
            @Valid @RequestBody AvailabilityDtos.ScheduleRequest request) {
        return availabilityService.updateWeeklyAvailability(availabilityId, request);
    }

    @PatchMapping("/availability/{availabilityId}/status")
    public AvailabilityDtos.ScheduleResponse setAvailabilityActive(
            @PathVariable Long availabilityId,
            @Valid @RequestBody AvailabilityDtos.StatusRequest request) {
        return request.active()
                ? availabilityService.activateAvailability(availabilityId)
                : availabilityService.deactivateAvailability(availabilityId);
    }

    @GetMapping("/availability/exceptions")
    public List<AvailabilityDtos.ExceptionResponse> getAvailabilityExceptions(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return availabilityService.getExceptionsInRange(doctorId, from, to);
    }

    @GetMapping("/availability/exceptions/{date}")
    public AvailabilityDtos.ExceptionResponse getAvailabilityException(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return availabilityService.getExceptionForDate(doctorId, date);
    }

    @PostMapping("/availability/exceptions/unavailable")
    public ResponseEntity<AvailabilityDtos.ExceptionResponse> createUnavailableDate(
            @Valid @RequestBody AvailabilityDtos.UnavailableDateRequest request) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(availabilityService.createUnavailableDate(doctorId, request));
    }

    @PostMapping("/availability/exceptions/custom-hours")
    public ResponseEntity<AvailabilityDtos.ExceptionResponse> createCustomHours(
            @Valid @RequestBody AvailabilityDtos.CustomHoursRequest request) {
        Long doctorId = doctorService.getCurrentProfile().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(availabilityService.createCustomHours(doctorId, request));
    }

    @GetMapping("/appointments")
    public Page<AppointmentDtos.DoctorViewResponse> getAppointments(
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            Pageable pageable) {
        return appointmentService.getDoctorAppointments(status, from, to, pageable);
    }

    @GetMapping("/appointments/{appointmentId}")
    public AppointmentDtos.DoctorViewResponse getAppointment(@PathVariable Long appointmentId) {
        return appointmentService.getDoctorAppointment(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/confirm")
    public AppointmentDtos.Response confirmAppointment(@PathVariable Long appointmentId) {
        return appointmentService.confirmForCurrentDoctor(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/reject")
    public AppointmentDtos.Response rejectAppointment(
            @PathVariable Long appointmentId,
            @Valid @RequestBody AppointmentDtos.ReasonRequest request) {
        return appointmentService.rejectForCurrentDoctor(appointmentId, request.reason());
    }

    @PostMapping("/appointments/{appointmentId}/complete")
    public AppointmentDtos.Response completeAppointment(@PathVariable Long appointmentId) {
        return appointmentService.completeForCurrentDoctor(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/cancel")
    public AppointmentDtos.Response cancelAppointment(
            @PathVariable Long appointmentId,
            @Valid @RequestBody AppointmentDtos.ReasonRequest request) {
        return appointmentService.cancelForCurrentDoctor(appointmentId, request.reason());
    }

    @GetMapping("/appointments/{appointmentId}/instruction")
    public DoctorInstructionDtos.Response getInstruction(@PathVariable Long appointmentId) {
        return instructionService.getByAppointmentId(appointmentId);
    }

    @PostMapping("/appointments/{appointmentId}/instruction")
    public ResponseEntity<DoctorInstructionDtos.Response> createInstruction(
            @PathVariable Long appointmentId,
            @Valid @RequestBody DoctorInstructionDtos.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(instructionService.create(appointmentId, request));
    }

    @PutMapping("/appointments/{appointmentId}/instruction")
    public DoctorInstructionDtos.Response updateInstruction(
            @PathVariable Long appointmentId,
            @Valid @RequestBody DoctorInstructionDtos.Request request) {
        return instructionService.update(appointmentId, request);
    }
}
