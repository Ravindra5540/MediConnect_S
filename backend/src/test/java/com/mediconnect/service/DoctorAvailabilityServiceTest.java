package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.AvailabilityDtos;
import com.mediconnect.entity.AvailabilityException;
import com.mediconnect.entity.DoctorAvailability;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.enums.AvailabilityExceptionType;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.AvailabilityExceptionRepository;
import com.mediconnect.repository.DoctorAvailabilityRepository;
import com.mediconnect.repository.DoctorProfileRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DoctorAvailabilityServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-28T03:30:00Z"), ZoneId.of("Asia/Kolkata"));

    @Mock
    private DoctorAvailabilityRepository availabilityRepository;
    @Mock
    private AvailabilityExceptionRepository exceptionRepository;
    @Mock
    private DoctorProfileRepository doctorRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private EntityManager entityManager;

    private DoctorAvailabilityService service() {
        return new DoctorAvailabilityService(
                availabilityRepository, exceptionRepository, doctorRepository, appointmentRepository,
                entityManager, CLOCK);
    }

    @Test
    void createsScheduleWithDefaultThirtyMinuteSlots() {
        DoctorAvailabilityService service = service();
        DoctorProfile doctor = org.mockito.Mockito.mock(DoctorProfile.class);
        when(doctor.getId()).thenReturn(10L);
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(doctor);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of());
        when(availabilityRepository.save(any(DoctorAvailability.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AvailabilityDtos.ScheduleResponse response = service.createWeeklyAvailability(
                10L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(9, 0), LocalTime.of(13, 0), null));

        assertEquals(30, response.slotDurationMinutes());
    }

    @Test
    void rejectsOverlappingActiveSchedule() {
        DoctorAvailabilityService service = service();
        DoctorAvailability existing = new DoctorAvailability();
        existing.setStartTime(LocalTime.of(9, 0));
        existing.setEndTime(LocalTime.of(11, 0));
        existing.setActive(true);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(existing));
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(org.mockito.Mockito.mock(DoctorProfile.class));

        assertThrows(ConflictException.class, () -> service.createWeeklyAvailability(
                10L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(10, 30), LocalTime.of(12, 30), 30)));
        org.mockito.Mockito.verify(availabilityRepository, org.mockito.Mockito.never())
                .save(any(DoctorAvailability.class));
    }

    @Test
    void allowsAdjacentIntervalsAndIgnoresInactiveOverlaps() {
        DoctorProfile doctor = org.mockito.Mockito.mock(DoctorProfile.class);
        when(doctor.getId()).thenReturn(10L);
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(doctor);
        DoctorAvailability inactive = new DoctorAvailability();
        inactive.setStartTime(LocalTime.of(9, 0));
        inactive.setEndTime(LocalTime.of(11, 0));
        inactive.setActive(false);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(inactive));
        when(availabilityRepository.save(any(DoctorAvailability.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AvailabilityDtos.ScheduleResponse response = service().createWeeklyAvailability(
                10L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(11, 0), LocalTime.of(13, 0), 30));

        assertEquals(LocalTime.of(11, 0), response.startTime());
        assertEquals(30, response.slotDurationMinutes());
    }

    @Test
    void reactivatesExactInactiveScheduleToRespectDatabaseUniqueConstraint() {
        DoctorAvailability inactive = new DoctorAvailability();
        inactive.setStartTime(LocalTime.of(9, 0));
        inactive.setEndTime(LocalTime.of(11, 0));
        inactive.setActive(false);
        DoctorProfile doctor = org.mockito.Mockito.mock(DoctorProfile.class);
        when(doctor.getId()).thenReturn(10L);
        inactive.setDoctor(doctor);
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(doctor);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(inactive));
        when(availabilityRepository.save(inactive)).thenReturn(inactive);

        AvailabilityDtos.ScheduleResponse response = service().createWeeklyAvailability(
                10L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(9, 0), LocalTime.of(11, 0), 30));

        assertEquals(true, response.active());
    }

    @Test
    void rejectsSlotThatDoesNotMatchTheWeeklyDurationAndAlignment() {
        DoctorAvailability schedule = new DoctorAvailability();
        schedule.setStartTime(LocalTime.of(9, 0));
        schedule.setEndTime(LocalTime.of(13, 0));
        schedule.setSlotDurationMinutes(30);
        schedule.setActive(true);
        when(exceptionRepository.findByDoctor_IdAndExceptionDate(10L, LocalDate.of(2027, 1, 4)))
                .thenReturn(Optional.empty());
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(schedule));

        assertThrows(BusinessRuleException.class, () -> service().getSlotDurationForAppointment(
                10L, LocalDateTime.of(2027, 1, 4, 9, 15), LocalDateTime.of(2027, 1, 4, 9, 45)));
    }

    @Test
    void customHoursUseTheSlotDurationOfTheirContainingWeeklyInterval() {
        AvailabilityException exception = new AvailabilityException();
        exception.setExceptionType(AvailabilityExceptionType.CUSTOM_HOURS);
        exception.setStartTime(LocalTime.of(10, 0));
        exception.setEndTime(LocalTime.of(12, 0));
        DoctorAvailability schedule = new DoctorAvailability();
        schedule.setStartTime(LocalTime.of(9, 0));
        schedule.setEndTime(LocalTime.of(13, 0));
        schedule.setSlotDurationMinutes(20);
        when(exceptionRepository.findByDoctor_IdAndExceptionDate(10L, LocalDate.of(2027, 1, 4)))
                .thenReturn(Optional.of(exception));
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(schedule));

        assertEquals(20, service().getSlotDurationForAppointment(
                10L, LocalDateTime.of(2027, 1, 4, 10, 20), LocalDateTime.of(2027, 1, 4, 10, 40)));
    }
}
