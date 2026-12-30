package com.mediconnect.service;

import java.time.Clock;
import java.time.Instant;

import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.Notification;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.NotificationRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final CurrentUserService currentUserService;
    private final Clock clock;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            AppointmentRepository appointmentRepository,
            CurrentUserService currentUserService,
            Clock clock) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.appointmentRepository = appointmentRepository;
        this.currentUserService = currentUserService;
        this.clock = clock;
    }

    @Transactional
    public NotificationDtos.Response create(@Valid NotificationDtos.CreateRequest request) {
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.userId()));
        Appointment appointment = request.relatedAppointmentId() == null
                ? null
                : appointmentRepository.findById(request.relatedAppointmentId())
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Appointment", request.relatedAppointmentId()));

        Notification notification = new Notification();
        notification.setUser(user);
        notification.setNotificationType(request.notificationType().trim());
        notification.setTitle(request.title().trim());
        notification.setMessage(request.message().trim());
        notification.setRelatedAppointment(appointment);
        notification.setRead(false);
        return toResponse(notificationRepository.save(notification));
    }

    public Page<NotificationDtos.Response> getByUser(
            @NotNull Long userId, @NotNull Pageable pageable) {
        return notificationRepository.findByUser_IdOrderByCreatedAtDesc(userId, pageable)
                .map(NotificationService::toResponse);
    }

    public Page<NotificationDtos.Response> getUnreadByUser(
            @NotNull Long userId, @NotNull Pageable pageable) {
        return notificationRepository.findByUser_IdAndReadFalseOrderByCreatedAtDesc(userId, pageable)
                .map(NotificationService::toResponse);
    }

    public Page<NotificationDtos.Response> getCurrentPatientNotifications(@NotNull Pageable pageable) {
        return getByUser(requireCurrentPatient().userId(), pageable);
    }

    public Page<NotificationDtos.Response> getCurrentPatientUnreadNotifications(@NotNull Pageable pageable) {
        return getUnreadByUser(requireCurrentPatient().userId(), pageable);
    }

    @Transactional
    public NotificationDtos.Response markCurrentPatientNotificationAsRead(@NotNull Long notificationId) {
        AuthenticatedUser currentUser = requireCurrentPatient();
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        if (!notification.getUser().getId().equals(currentUser.userId())) {
            throw new AccessDeniedException("The authenticated patient cannot access this notification.");
        }
        return markAsRead(notificationId);
    }

    @Transactional
    public int markCurrentPatientNotificationsAsRead() {
        return markAllAsRead(requireCurrentPatient().userId());
    }

    @Transactional
    public NotificationDtos.Response markAsRead(@NotNull Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", notificationId));
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now(clock));
            notificationRepository.save(notification);
        }
        return toResponse(notification);
    }

    @Transactional
    public int markAllAsRead(@NotNull Long userId) {
        return notificationRepository.markAllAsReadForUser(userId, Instant.now(clock));
    }

    private static NotificationDtos.Response toResponse(Notification notification) {
        return new NotificationDtos.Response(
                notification.getId(),
                notification.getUser().getId(),
                notification.getNotificationType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getRelatedAppointment() == null
                        ? null
                        : notification.getRelatedAppointment().getId(),
                notification.isRead(),
                notification.getCreatedAt(),
                notification.getReadAt());
    }

    private AuthenticatedUser requireCurrentPatient() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new AccessDeniedException("Notification access is restricted to patients.");
        }
        return currentUser;
    }
}
