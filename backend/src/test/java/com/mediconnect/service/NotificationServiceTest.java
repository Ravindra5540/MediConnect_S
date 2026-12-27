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

    @Test
    void marksNotificationReadOnceWithIstClockInstant() {
        NotificationService service = new NotificationService(
                notificationRepository, userRepository, appointmentRepository, CLOCK);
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
                notificationRepository, userRepository, appointmentRepository, CLOCK);
        when(notificationRepository.markAllAsReadForUser(7L, CLOCK.instant())).thenReturn(3);

        org.junit.jupiter.api.Assertions.assertEquals(3, service.markAllAsRead(7L));
        verify(notificationRepository).markAllAsReadForUser(7L, CLOCK.instant());
    }
}
