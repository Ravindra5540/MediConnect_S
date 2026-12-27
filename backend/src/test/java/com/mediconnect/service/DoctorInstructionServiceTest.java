package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.DoctorInstructionDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorInstruction;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorInstructionRepository;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DoctorInstructionServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-04T03:30:00Z"), ZoneId.of("Asia/Kolkata"));

    @Mock
    private DoctorInstructionRepository instructionRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private UserRepository userRepository;

    @Test
    void refusesSecondInstructionForAnAppointment() {
        DoctorInstructionService service = new DoctorInstructionService(
                instructionRepository, appointmentRepository, userRepository, CLOCK);
        Appointment appointment = new Appointment();
        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setStartAt(LocalDateTime.now(CLOCK).plusDays(1));
        when(appointmentRepository.findById(3L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(4L)).thenReturn(Optional.of(org.mockito.Mockito.mock(User.class)));
        when(instructionRepository.existsByAppointment_Id(3L)).thenReturn(true);

        assertThrows(ConflictException.class, () -> service.create(
                3L, 4L, new DoctorInstructionDtos.Request("Drink warm water.")));
        verify(instructionRepository, never()).save(any(DoctorInstruction.class));
    }
}
