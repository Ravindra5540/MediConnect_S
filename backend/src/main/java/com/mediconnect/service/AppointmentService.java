package com.mediconnect.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final PatientProfileRepository patientProfileRepository;
    private final DoctorProfileRepository doctorProfileRepository;
    private final UserRepository userRepository;
    private final DoctorAvailabilityService availabilityService;
    private final AppointmentStatusHistoryService historyService;
    private final NotificationService notificationService;
    private final CurrentUserService currentUserService;
    private final EntityManager entityManager;
    private final Clock clock;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            PatientProfileRepository patientProfileRepository,
            DoctorProfileRepository doctorProfileRepository,
            UserRepository userRepository,
            DoctorAvailabilityService availabilityService,
            AppointmentStatusHistoryService historyService,
            NotificationService notificationService,
            CurrentUserService currentUserService,
            EntityManager entityManager,
            Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.patientProfileRepository = patientProfileRepository;
        this.doctorProfileRepository = doctorProfileRepository;
        this.userRepository = userRepository;
        this.availabilityService = availabilityService;
        this.historyService = historyService;
        this.notificationService = notificationService;
        this.currentUserService = currentUserService;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AppointmentDtos.Response book(
            @NotNull Long patientUserId, @Valid AppointmentDtos.BookRequest request) {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, patientUserId);
        DoctorProfile doctor = entityManager.find(
                DoctorProfile.class, request.doctorId(), LockModeType.PESSIMISTIC_WRITE);
        if (doctor == null) {
            throw new ResourceNotFoundException("Doctor profile", request.doctorId());
        }
        if (!doctor.getUser().isActive()
                || !doctor.isAcceptingAppointments()
                || !doctor.getSpecialist().isActive()) {
            throw new BusinessRuleException("The selected doctor is not accepting appointments.");
        }
        if (request.startAt() == null || !request.startAt().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Appointments cannot be booked for a past or current time.");
        }

        User patientUser = userRepository.findById(patientUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", patientUserId));
        if (patientUser.getRole() != UserRole.PATIENT || !patientUser.isActive()) {
            throw new BusinessRuleException("An active PATIENT user is required to book an appointment.");
        }
        PatientProfile patient = patientProfileRepository.findByUser_Id(patientUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", patientUserId));

        availabilityService.getSlotDurationForAppointment(
                doctor.getId(), request.startAt(), request.endAt());
        if (appointmentRepository.countOverlappingPendingOrConfirmedAppointments(
                doctor.getId(), request.startAt(), request.endAt()) > 0) {
            throw new BusinessRuleException("The requested appointment time is already reserved.");
        }

        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setStartAt(request.startAt());
        appointment.setEndAt(request.endAt());
        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setReasonForVisit(request.reasonForVisit().trim());
        appointment.setPatientNotes(request.patientNotes() == null ? null : request.patientNotes().trim());
        Appointment saved = appointmentRepository.saveAndFlush(appointment);

        historyService.recordStatusChange(
                saved, null, AppointmentStatus.PENDING, currentUser.userId(), "Appointment booked.");
        notifyAppointmentParties(
                saved,
                "APPOINTMENT_BOOKED",
                "Appointment request submitted",
                "An appointment request has been submitted for " + saved.getStartAt() + ".");
        return toResponse(saved);
    }

    public AppointmentDtos.Response getById(@NotNull Long appointmentId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        currentUserService.requireAppointmentOwner(
                appointment.getPatient().getUser().getId(),
                appointment.getDoctor().getUser().getId());
        return toResponse(appointment);
    }

    public Page<AppointmentDtos.Response> getByPatient(
            @NotNull Long patientUserId, @NotNull Pageable pageable) {
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, patientUserId);
        PatientProfile patient = patientProfileRepository.findByUser_Id(patientUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", patientUserId));
        return appointmentRepository.findByPatient_IdOrderByStartAtDesc(patient.getId(), pageable)
                .map(AppointmentService::toResponse);
    }

    public Page<AppointmentDtos.Response> getByDoctor(
            @NotNull Long doctorProfileId, @NotNull Pageable pageable) {
        DoctorProfile doctor = requireDoctor(doctorProfileId);
        currentUserService.requireRoleOwnerOrAdmin(UserRole.DOCTOR, doctor.getUser().getId());
        return appointmentRepository.findByDoctor_IdOrderByStartAtAsc(doctorProfileId, pageable)
                .map(AppointmentService::toResponse);
    }

    public Page<AppointmentDtos.Response> getByStatus(
            @NotNull AppointmentStatus status, @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        return appointmentRepository.findByStatusOrderByStartAtAsc(status, pageable)
                .map(AppointmentService::toResponse);
    }

    public Page<AppointmentDtos.Response> getUpcomingForPatient(
            @NotNull Long patientUserId, @NotNull Pageable pageable) {
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, patientUserId);
        PatientProfile patient = patientProfileRepository.findByUser_Id(patientUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", patientUserId));
        return appointmentRepository.findUpcomingForPatient(
                        patient.getId(), LocalDateTime.now(clock), pageable)
                .map(AppointmentService::toResponse);
    }

    public Page<AppointmentDtos.Response> getUpcomingForDoctor(
            @NotNull Long doctorProfileId, @NotNull Pageable pageable) {
        DoctorProfile doctor = requireDoctor(doctorProfileId);
        currentUserService.requireRoleOwnerOrAdmin(UserRole.DOCTOR, doctor.getUser().getId());
        return appointmentRepository.findUpcomingForDoctor(
                        doctorProfileId, LocalDateTime.now(clock), pageable)
                .map(AppointmentService::toResponse);
    }

    @Transactional
    public AppointmentDtos.Response confirm(@NotNull Long appointmentId, @NotNull Long actingUserId) {
        return transition(appointmentId, actingUserId, AppointmentStatus.CONFIRMED, null,
                List.of(AppointmentStatus.PENDING));
    }

    @Transactional
    public AppointmentDtos.Response reject(
            @NotNull Long appointmentId, @NotNull Long actingUserId, String reason) {
        requireReason(reason, "A rejection reason is required.");
        return toResponse(transitionEntity(
                appointmentId, actingUserId, AppointmentStatus.REJECTED, reason,
                List.of(AppointmentStatus.PENDING)));
    }

    @Transactional
    public AppointmentDtos.Response complete(@NotNull Long appointmentId, @NotNull Long actingUserId) {
        Appointment appointment = transitionEntity(
                appointmentId, actingUserId, AppointmentStatus.COMPLETED, null,
                List.of(AppointmentStatus.CONFIRMED));
        return toResponse(appointment);
    }

    @Transactional
    public AppointmentDtos.Response cancel(
            @NotNull Long appointmentId, @NotNull Long actingUserId, String reason) {
        requireReason(reason, "A cancellation reason is required.");
        return toResponse(transitionEntity(
                appointmentId, actingUserId, AppointmentStatus.CANCELLED, reason,
                List.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED)));
    }

    private AppointmentDtos.Response transition(
            Long appointmentId,
            Long actingUserId,
            AppointmentStatus newStatus,
            String reason,
            List<AppointmentStatus> allowedOldStatuses) {
        return toResponse(transitionEntity(appointmentId, actingUserId, newStatus, reason, allowedOldStatuses));
    }

    private Appointment transitionEntity(
            Long appointmentId,
            Long actingUserId,
            AppointmentStatus newStatus,
            String reason,
            List<AppointmentStatus> allowedOldStatuses) {
        AuthenticatedUser currentUser = currentUserService.requireActingUser(actingUserId);
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        requireTransitionOwner(currentUser, appointment, newStatus);
        entityManager.lock(appointment.getDoctor(), LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(appointment);

        AppointmentStatus oldStatus = appointment.getStatus();
        if (!allowedOldStatuses.contains(oldStatus)) {
            throw new BusinessRuleException(
                    "Cannot transition appointment from " + oldStatus + " to " + newStatus + ".");
        }
        User actor = userRepository.findById(actingUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", actingUserId));

        appointment.setStatus(newStatus);
        if (newStatus == AppointmentStatus.REJECTED) {
            appointment.setRejectionReason(reason.trim());
        } else if (newStatus == AppointmentStatus.CANCELLED) {
            appointment.setCancellationReason(reason.trim());
        }
        Appointment saved = appointmentRepository.saveAndFlush(appointment);
        historyService.recordStatusChange(saved, oldStatus, newStatus, actor.getId(), reason);
        notifyOtherAppointmentParty(
                saved,
                actor.getId(),
                "APPOINTMENT_STATUS_CHANGED",
                "Appointment " + newStatus.name().toLowerCase(),
                "The appointment status is now " + newStatus.name() + ".");
        return saved;
    }

    private static void requireTransitionOwner(
            AuthenticatedUser actor, Appointment appointment, AppointmentStatus newStatus) {
        if (actor.role() == UserRole.ADMIN) {
            return;
        }
        Long patientUserId = appointment.getPatient().getUser().getId();
        Long doctorUserId = appointment.getDoctor().getUser().getId();
        boolean assignedPatient = actor.role() == UserRole.PATIENT
                && Objects.equals(actor.userId(), patientUserId);
        boolean assignedDoctor = actor.role() == UserRole.DOCTOR
                && Objects.equals(actor.userId(), doctorUserId);
        if (newStatus == AppointmentStatus.CANCELLED && (assignedPatient || assignedDoctor)) {
            return;
        }
        if (newStatus != AppointmentStatus.CANCELLED && assignedDoctor) {
            return;
        }
        throw new org.springframework.security.access.AccessDeniedException(
                "The authenticated user cannot make this appointment status change.");
    }

    private void notifyAppointmentParties(
            Appointment appointment, String type, String title, String message) {
        Long patientUserId = appointment.getPatient().getUser().getId();
        Long doctorUserId = appointment.getDoctor().getUser().getId();
        createNotification(patientUserId, type, title, message, appointment.getId());
        if (!Objects.equals(patientUserId, doctorUserId)) {
            createNotification(doctorUserId, type, title, message, appointment.getId());
        }
    }

    private void notifyOtherAppointmentParty(
            Appointment appointment,
            Long actingUserId,
            String type,
            String title,
            String message) {
        Long patientUserId = appointment.getPatient().getUser().getId();
        Long doctorUserId = appointment.getDoctor().getUser().getId();
        if (Objects.equals(actingUserId, patientUserId)) {
            createNotification(doctorUserId, type, title, message, appointment.getId());
        } else if (Objects.equals(actingUserId, doctorUserId)) {
            createNotification(patientUserId, type, title, message, appointment.getId());
        } else {
            notifyAppointmentParties(appointment, type, title, message);
        }
    }

    private void createNotification(Long userId, String type, String title, String message, Long appointmentId) {
        notificationService.create(new NotificationDtos.CreateRequest(
                userId, type, title, message, appointmentId));
    }

    private DoctorProfile requireDoctor(Long doctorProfileId) {
        return doctorProfileRepository.findById(doctorProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", doctorProfileId));
    }

    private static void requireReason(String reason, String message) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException(message);
        }
        if (reason.length() > 1000) {
            throw new BusinessRuleException("Appointment status reason cannot exceed 1000 characters.");
        }
    }

    private static AppointmentDtos.Response toResponse(Appointment appointment) {
        return new AppointmentDtos.Response(
                appointment.getId(),
                appointment.getPatient().getId(),
                appointment.getPatient().getUser().getId(),
                appointment.getDoctor().getId(),
                appointment.getDoctor().getUser().getId(),
                appointment.getStartAt(),
                appointment.getEndAt(),
                appointment.getStatus(),
                appointment.getReasonForVisit(),
                appointment.getPatientNotes(),
                appointment.getRejectionReason(),
                appointment.getCancellationReason(),
                appointment.getCreatedAt(),
                appointment.getUpdatedAt());
    }
}
