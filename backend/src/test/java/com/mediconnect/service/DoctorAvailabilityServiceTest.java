package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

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
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.AvailabilityException;
import com.mediconnect.entity.DoctorAvailability;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.Specialist;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AvailabilityExceptionType;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.AvailabilityExceptionRepository;
import com.mediconnect.repository.DoctorAvailabilityRepository;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.junit.jupiter.api.AfterEach;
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

    private DoctorProfile ownerProfile;

    private DoctorAvailabilityService service() {
        User user = org.mockito.Mockito.mock(User.class);
        ownerProfile = org.mockito.Mockito.mock(DoctorProfile.class);
        lenient().when(user.getId()).thenReturn(20L);
        lenient().when(ownerProfile.getId()).thenReturn(10L);
        lenient().when(ownerProfile.getUser()).thenReturn(user);
        lenient().when(doctorRepository.findById(10L)).thenReturn(Optional.of(ownerProfile));
        authenticate(20L, UserRole.DOCTOR);
        return new DoctorAvailabilityService(
                availabilityRepository, exceptionRepository, doctorRepository, appointmentRepository,
                entityManager, CLOCK, new CurrentUserService());
    }

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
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
        inactive.setDayOfWeek(1);
        inactive.setSlotDurationMinutes(30);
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
        inactive.setDayOfWeek(1);
        inactive.setSlotDurationMinutes(30);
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

    @Test
    void rejectsAvailabilityAccessForAnotherDoctor() {
        DoctorAvailabilityService service = service();
        authenticate(99L, UserRole.DOCTOR);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getDoctorAvailability(10L));
    }

    @Test
    void patientSlotSearchExcludesReservedIntervalsAndOnlyReturnsFutureSlots() {
        DoctorAvailabilityService service = patientAvailabilityService();
        LocalDate date = LocalDate.of(2026, 12, 28);
        DoctorAvailability schedule = new DoctorAvailability();
        schedule.setStartTime(LocalTime.of(10, 0));
        schedule.setEndTime(LocalTime.of(11, 0));
        schedule.setSlotDurationMinutes(30);
        schedule.setActive(true);
        Appointment reserved = new Appointment();
        reserved.setStartAt(date.atTime(10, 30));
        reserved.setEndAt(date.atTime(11, 0));
        when(exceptionRepository.findByDoctor_IdAndExceptionDate(10L, date))
                .thenReturn(Optional.empty());
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(schedule));
        when(appointmentRepository.findReservedAppointmentsForDoctorOnDate(
                10L, date.atStartOfDay(), date.plusDays(1).atStartOfDay()))
                .thenReturn(List.of(reserved));

        List<AvailabilityDtos.AvailableSlotResponse> slots =
                service.getAvailableSlotsForPatients(10L, date);

        assertEquals(1, slots.size());
        assertEquals(date.atTime(10, 0), slots.getFirst().startAt());
        assertEquals(date.atTime(10, 30), slots.getFirst().endAt());
    }

    @Test
    void unavailableDatesExposeNoBookableSlots() {
        DoctorAvailabilityService service = patientAvailabilityService();
        LocalDate date = LocalDate.of(2026, 12, 29);
        AvailabilityException exception = new AvailabilityException();
        exception.setExceptionType(AvailabilityExceptionType.UNAVAILABLE);
        when(exceptionRepository.findByDoctor_IdAndExceptionDate(10L, date))
                .thenReturn(Optional.of(exception));

        assertEquals(List.of(), service.getAvailableSlotsForPatients(10L, date));
    }

    @Test
    void rejectsPastDateSlotSearch() {
        DoctorAvailabilityService service = patientAvailabilityService();

        assertThrows(BusinessRuleException.class, () -> service.getAvailableSlotsForPatients(
                10L, LocalDate.of(2026, 12, 27)));
    }

    @Test
    void weeklyUpdateCannotInvalidateAnExistingReservedAppointment() {
        DoctorAvailabilityService service = service();
        DoctorAvailability schedule = weeklySchedule(5L);
        Appointment appointment = reservedAppointment();
        when(availabilityRepository.findById(5L)).thenReturn(Optional.of(schedule));
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(ownerProfile);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(schedule));
        when(availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(10L))
                .thenReturn(List.of(schedule));
        when(appointmentRepository.findReservedAppointmentsForDoctor(10L, LocalDateTime.now(CLOCK)))
                .thenReturn(List.of(appointment));

        assertThrows(ConflictException.class, () -> service.updateWeeklyAvailability(
                5L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(10, 0), LocalTime.of(12, 0), 30)));
    }

    @Test
    void deactivationCannotInvalidateAnExistingReservedAppointment() {
        DoctorAvailabilityService service = service();
        DoctorAvailability schedule = weeklySchedule(6L);
        Appointment appointment = reservedAppointment();
        when(availabilityRepository.findById(6L)).thenReturn(Optional.of(schedule));
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(ownerProfile);
        when(availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(10L))
                .thenReturn(List.of(schedule));
        when(appointmentRepository.findReservedAppointmentsForDoctor(10L, LocalDateTime.now(CLOCK)))
                .thenReturn(List.of(appointment));

        assertThrows(ConflictException.class, () -> service.deactivateAvailability(6L));
    }

    @Test
    void reactivationCannotChangeSlotDurationForAnExistingReservedAppointment() {
        DoctorAvailabilityService service = service();
        DoctorAvailability schedule = weeklySchedule(7L);
        schedule.setActive(false);
        Appointment appointment = reservedAppointment();
        when(entityManager.find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(ownerProfile);
        when(availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(10L, 1))
                .thenReturn(List.of(schedule));
        when(availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(10L))
                .thenReturn(List.of(schedule));
        when(appointmentRepository.findReservedAppointmentsForDoctor(10L, LocalDateTime.now(CLOCK)))
                .thenReturn(List.of(appointment));

        assertThrows(ConflictException.class, () -> service.createWeeklyAvailability(
                10L, new AvailabilityDtos.ScheduleRequest(
                        1, LocalTime.of(9, 0), LocalTime.of(11, 0), 60)));
    }

    private DoctorAvailability weeklySchedule(Long id) {
        DoctorAvailability schedule = new DoctorAvailability();
        org.springframework.test.util.ReflectionTestUtils.setField(schedule, "id", id);
        schedule.setDoctor(ownerProfile);
        schedule.setDayOfWeek(1);
        schedule.setStartTime(LocalTime.of(9, 0));
        schedule.setEndTime(LocalTime.of(11, 0));
        schedule.setSlotDurationMinutes(30);
        schedule.setActive(true);
        return schedule;
    }

    private DoctorAvailabilityService patientAvailabilityService() {
        User doctorUser = org.mockito.Mockito.mock(User.class);
        Specialist specialist = org.mockito.Mockito.mock(Specialist.class);
        ownerProfile = org.mockito.Mockito.mock(DoctorProfile.class);
        when(ownerProfile.getUser()).thenReturn(doctorUser);
        when(ownerProfile.getSpecialist()).thenReturn(specialist);
        when(ownerProfile.isAcceptingAppointments()).thenReturn(true);
        when(doctorUser.isActive()).thenReturn(true);
        when(specialist.isActive()).thenReturn(true);
        when(doctorRepository.findWithAccountAndSpecialistById(10L))
                .thenReturn(Optional.of(ownerProfile));
        authenticate(40L, UserRole.PATIENT);
        return new DoctorAvailabilityService(
                availabilityRepository, exceptionRepository, doctorRepository, appointmentRepository,
                entityManager, CLOCK, new CurrentUserService());
    }

    private Appointment reservedAppointment() {
        Appointment appointment = new Appointment();
        appointment.setStartAt(LocalDateTime.of(2027, 1, 4, 9, 30));
        appointment.setEndAt(LocalDateTime.of(2027, 1, 4, 10, 0));
        appointment.setStatus(AppointmentStatus.PENDING);
        return appointment;
    }

    private static void authenticate(Long userId, UserRole role) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, role.name().toLowerCase() + "@example.com", role),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_" + role.name())));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }
}
