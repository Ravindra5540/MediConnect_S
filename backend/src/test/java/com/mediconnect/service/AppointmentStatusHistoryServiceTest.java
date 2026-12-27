package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.mediconnect.dto.AppointmentStatusHistoryDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.AppointmentStatusHistory;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.repository.AppointmentStatusHistoryRepository;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AppointmentStatusHistoryServiceTest {

    @Mock
    private AppointmentStatusHistoryRepository historyRepository;
    @Mock
    private UserRepository userRepository;

    @Test
    void recordsInitialBookingWithNullOldStatusAndResponsibleUser() {
        AppointmentStatusHistoryService service =
                new AppointmentStatusHistoryService(historyRepository, userRepository);
        Appointment appointment = org.mockito.Mockito.mock(Appointment.class);
        when(appointment.getId()).thenReturn(15L);
        User actor = org.mockito.Mockito.mock(User.class);
        when(actor.getId()).thenReturn(20L);
        when(userRepository.findById(20L)).thenReturn(Optional.of(actor));
        when(historyRepository.save(any(AppointmentStatusHistory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AppointmentStatusHistoryDtos.Response result = service.recordStatusChange(
                appointment, null, AppointmentStatus.PENDING, 20L, "Appointment booked.");

        assertEquals(null, result.oldStatus());
        assertEquals(AppointmentStatus.PENDING, result.newStatus());
        assertEquals(20L, result.changedByUserId());
    }
}
