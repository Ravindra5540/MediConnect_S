package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.entity.Notification;
import com.mediconnect.entity.User;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.NotificationRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-04T03:30:00Z"), ZoneId.of("Asia/Kolkata"));

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AppointmentRepository appointmentRepository;

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void marksNotificationReadOnceWithIstClockInstant() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        Notification notification = new Notification();
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(7L);
        notification.setUser(user);
        when(notificationRepository.findById(9L)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        authenticate(UserRole.PATIENT, 7L);

        NotificationDtos.Response response = service.markCurrentNotificationAsRead(9L);

        assertTrue(response.read());
        org.junit.jupiter.api.Assertions.assertEquals(CLOCK.instant(), response.readAt());
        verify(notificationRepository).save(notification);
    }

    @Test
    void bulkMarksOnlyUnreadNotificationsForRequestedUser() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        when(notificationRepository.markAllAsReadForUser(7L, CLOCK.instant())).thenReturn(3);
        authenticate(UserRole.PATIENT, 7L);

        org.junit.jupiter.api.Assertions.assertEquals(3, service.markCurrentNotificationsAsRead());
        verify(notificationRepository).markAllAsReadForUser(7L, CLOCK.instant());
    }

    @Test
    void currentUserCanOnlyMarkTheirOwnNotificationAsRead() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        User owner = org.mockito.Mockito.mock(User.class);
        when(owner.getId()).thenReturn(8L);
        Notification notification = new Notification();
        notification.setUser(owner);
        when(notificationRepository.findById(9L)).thenReturn(Optional.of(notification));
        authenticate(UserRole.DOCTOR, 7L);

        org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> service.markCurrentNotificationAsRead(9L));
        org.mockito.Mockito.verify(notificationRepository, org.mockito.Mockito.never())
                .save(notification);
    }

    @Test
    void currentUserListQueriesOnlyTheirNotificationsAndUnreadPageIncludesCountMetadata() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        PageRequest pageRequest = PageRequest.of(0, 1);
        Page<Notification> unreadPage = new PageImpl<>(java.util.List.of(), pageRequest, 4);
        when(notificationRepository.findByUser_IdAndReadFalseOrderByCreatedAtDesc(7L, pageRequest))
                .thenReturn(unreadPage);
        authenticate(UserRole.ADMIN, 7L);

        Page<NotificationDtos.Response> response = service.getCurrentUnreadNotifications(pageRequest);

        org.junit.jupiter.api.Assertions.assertEquals(4, response.getTotalElements());
        verify(notificationRepository)
                .findByUser_IdAndReadFalseOrderByCreatedAtDesc(eq(7L), eq(pageRequest));
    }

    private static void authenticate(UserRole role, Long userId) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, role.name().toLowerCase() + "@example.test", role),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_" + role.name())));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }
}
