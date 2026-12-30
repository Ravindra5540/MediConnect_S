package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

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

        NotificationDtos.Response response = service.markAsRead(9L);

        assertTrue(response.read());
        org.junit.jupiter.api.Assertions.assertEquals(CLOCK.instant(), response.readAt());
        verify(notificationRepository).save(notification);
    }

    @Test
    void bulkMarksOnlyUnreadNotificationsForRequestedUser() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        when(notificationRepository.markAllAsReadForUser(7L, CLOCK.instant())).thenReturn(3);

        org.junit.jupiter.api.Assertions.assertEquals(3, service.markAllAsRead(7L));
        verify(notificationRepository).markAllAsReadForUser(7L, CLOCK.instant());
    }

    @Test
    void patientCannotMarkAnotherUsersNotificationAsRead() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, new CurrentUserService(), CLOCK);
        User owner = org.mockito.Mockito.mock(User.class);
        when(owner.getId()).thenReturn(8L);
        Notification notification = new Notification();
        notification.setUser(owner);
        when(notificationRepository.findById(9L)).thenReturn(Optional.of(notification));
        authenticatePatient(7L);

        org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> service.markCurrentPatientNotificationAsRead(9L));
        org.mockito.Mockito.verify(notificationRepository, org.mockito.Mockito.never())
                .save(notification);
    }

    private static void authenticatePatient(Long userId) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, "patient@example.test", UserRole.PATIENT),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_PATIENT")));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }
}
