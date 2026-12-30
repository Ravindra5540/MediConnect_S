package com.mediconnect.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.dto.PatientDtos;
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
import org.springframework.data.domain.PageRequest;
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PatientDtos.AppointmentResponse bookForCurrentPatient(
            @Valid AppointmentDtos.BookRequest request) {
        Long patientUserId = requireCurrentPatientUser().userId();
        AppointmentDtos.Response booked = book(patientUserId, request);
        return getCurrentPatientAppointment(booked.id());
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

    public PatientDtos.DashboardResponse getPatientDashboard() {
        PatientProfile patient = requireCurrentPatientProfile();
        Long patientId = patient.getId();
        LocalDateTime now = LocalDateTime.now(clock);
        PatientDtos.AppointmentResponse upcoming = appointmentRepository.findUpcomingForPatient(
                        patientId, now, PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .map(AppointmentService::toPatientResponse)
                .orElse(null);
        List<PatientDtos.AppointmentResponse> recent = appointmentRepository
                .findTop5ByPatient_IdOrderByCreatedAtDescIdDesc(patientId)
                .stream()
                .map(AppointmentService::toPatientResponse)
                .toList();
        return new PatientDtos.DashboardResponse(
                "Welcome, " + patient.getFullName(),
                true,
                upcoming,
                appointmentRepository.countByPatient_IdAndStatus(patientId, AppointmentStatus.PENDING),
                appointmentRepository.countByPatient_IdAndStatus(patientId, AppointmentStatus.CONFIRMED),
                appointmentRepository.countByPatient_IdAndStatus(patientId, AppointmentStatus.COMPLETED),
                recent);
    }

    public Page<PatientDtos.AppointmentResponse> getCurrentPatientAppointments(
            AppointmentStatus status, LocalDate from, LocalDate to, Pageable pageable) {
        PatientProfile patient = requireCurrentPatientProfile();
        if (from != null && to != null && to.isBefore(from)) {
            throw new BusinessRuleException("The appointment date range end cannot precede its start.");
        }
        LocalDateTime fromDateTime = from == null ? null : from.atStartOfDay();
        LocalDateTime toExclusive = to == null ? null : to.plusDays(1).atStartOfDay();
        return appointmentRepository.findForPatient(
                        patient.getId(), status, fromDateTime, toExclusive, pageable)
                .map(AppointmentService::toPatientResponse);
    }

    public Page<PatientDtos.AppointmentResponse> getCurrentPatientUpcomingAppointments(
            Pageable pageable) {
        PatientProfile patient = requireCurrentPatientProfile();
        return appointmentRepository.findUpcomingForPatient(
                        patient.getId(), LocalDateTime.now(clock), pageable)
                .map(AppointmentService::toPatientResponse);
    }

    public PatientDtos.AppointmentResponse getCurrentPatientAppointment(@NotNull Long appointmentId) {
        AuthenticatedUser currentUser = requireCurrentPatientUser();
        Appointment appointment = appointmentRepository.findWithParticipantsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        if (!Objects.equals(currentUser.userId(), appointment.getPatient().getUser().getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "The authenticated patient cannot access this appointment.");
        }
        return toPatientResponse(appointment);
    }

    @Transactional
    public PatientDtos.AppointmentResponse cancelForCurrentPatient(
            @NotNull Long appointmentId, @NotNull String reason) {
        Long patientUserId = requireCurrentPatientUser().userId();
        cancel(appointmentId, patientUserId, reason);
        return getCurrentPatientAppointment(appointmentId);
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

    public DoctorDtos.DashboardResponse getDoctorDashboard() {
        DoctorProfile doctor = requireCurrentDoctorProfile();
        Long doctorId = doctor.getId();
        LocalDate today = LocalDate.now(clock);
        LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime nextDay = today.plusDays(1).atStartOfDay();
        List<AppointmentDtos.DoctorViewResponse> recent = appointmentRepository
                .findTop5ByDoctor_IdOrderByCreatedAtDescIdDesc(doctorId)
                .stream()
                .map(AppointmentService::toDoctorViewResponse)
                .toList();
        return new DoctorDtos.DashboardResponse(
                appointmentRepository.countByDoctor_Id(doctorId),
                appointmentRepository.countByDoctor_IdAndStatus(doctorId, AppointmentStatus.PENDING),
                appointmentRepository.countByDoctor_IdAndStatus(doctorId, AppointmentStatus.CONFIRMED),
                appointmentRepository.countByDoctor_IdAndStatus(doctorId, AppointmentStatus.COMPLETED),
                appointmentRepository.countByDoctor_IdAndStartAtGreaterThanEqualAndStartAtLessThan(
                        doctorId, dayStart, nextDay),
                appointmentRepository.countUpcomingForDoctor(doctorId, LocalDateTime.now(clock)),
                recent);
    }

    public Page<AppointmentDtos.DoctorViewResponse> getDoctorAppointments(
            AppointmentStatus status,
            LocalDateTime from,
            LocalDateTime to,
            Pageable pageable) {
        DoctorProfile doctor = requireCurrentDoctorProfile();
        validateAppointmentDateRange(from, to);
        return appointmentRepository.findForAdmin(status, from, to, doctor.getId(), null, pageable)
                .map(AppointmentService::toDoctorViewResponse);
    }

    public AppointmentDtos.DoctorViewResponse getDoctorAppointment(@NotNull Long appointmentId) {
        AuthenticatedUser currentUser = requireCurrentDoctorUser();
        Appointment appointment = appointmentRepository.findWithParticipantsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        if (!Objects.equals(currentUser.userId(), appointment.getDoctor().getUser().getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "The authenticated doctor cannot access this appointment.");
        }
        return toDoctorViewResponse(appointment);
    }

    @Transactional
    public AppointmentDtos.Response confirmForCurrentDoctor(@NotNull Long appointmentId) {
        return confirm(appointmentId, requireCurrentDoctorUser().userId());
    }

    @Transactional
    public AppointmentDtos.Response rejectForCurrentDoctor(
            @NotNull Long appointmentId, @NotNull String reason) {
        return reject(appointmentId, requireCurrentDoctorUser().userId(), reason);
    }

    @Transactional
    public AppointmentDtos.Response completeForCurrentDoctor(@NotNull Long appointmentId) {
        return complete(appointmentId, requireCurrentDoctorUser().userId());
    }

    @Transactional
    public AppointmentDtos.Response cancelForCurrentDoctor(
            @NotNull Long appointmentId, @NotNull String reason) {
        return cancel(appointmentId, requireCurrentDoctorUser().userId(), reason);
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

    private DoctorProfile requireCurrentDoctorProfile() {
        AuthenticatedUser currentUser = requireCurrentDoctorUser();
        return doctorProfileRepository.findByUser_Id(currentUser.userId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Doctor profile for user", currentUser.userId()));
    }

    private AuthenticatedUser requireCurrentDoctorUser() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.DOCTOR) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "This operation is restricted to doctors.");
        }
        return currentUser;
    }

    private AuthenticatedUser requireCurrentPatientUser() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "This operation is restricted to patients.");
        }
        return currentUser;
    }

    private PatientProfile requireCurrentPatientProfile() {
        AuthenticatedUser currentUser = requireCurrentPatientUser();
        return patientProfileRepository.findByUser_Id(currentUser.userId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Patient profile for user", currentUser.userId()));
    }

    private static void validateAppointmentDateRange(LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BusinessRuleException("The appointment date range end cannot precede its start.");
        }
    }

    private static void requireReason(String reason, String message) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException(message);
        }
        if (reason.length() > 1000) {
            throw new BusinessRuleException("Appointment status reason cannot exceed 1000 characters.");
        }
    }

    static AppointmentDtos.Response toResponse(Appointment appointment) {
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

    private static AppointmentDtos.DoctorViewResponse toDoctorViewResponse(Appointment appointment) {
        return new AppointmentDtos.DoctorViewResponse(
                toResponse(appointment),
                new AppointmentDtos.PatientSummary(
                        appointment.getPatient().getId(),
                        appointment.getPatient().getFullName(),
                        appointment.getPatient().getPhone()));
    }

    private static PatientDtos.AppointmentResponse toPatientResponse(Appointment appointment) {
        DoctorProfile doctor = appointment.getDoctor();
        return new PatientDtos.AppointmentResponse(
                appointment.getId(),
                new PatientDtos.AppointmentDoctorSummary(
                        doctor.getId(),
                        doctor.getFullName(),
                        doctor.getQualification(),
                        doctor.getSpecialist().getName(),
                        doctor.getConsultationFee(),
                        doctor.getProfileImageUrl()),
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
