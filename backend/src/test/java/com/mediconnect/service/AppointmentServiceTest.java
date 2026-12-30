package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.Specialist;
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-04T03:30:00Z"), ZoneId.of("Asia/Kolkata"));
    private static final LocalDateTime START = LocalDateTime.of(2027, 1, 4, 10, 0);
    private static final LocalDateTime END = START.plusMinutes(30);

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private PatientProfileRepository patientProfileRepository;
    @Mock
    private DoctorProfileRepository doctorProfileRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DoctorAvailabilityService availabilityService;
    @Mock
    private AppointmentStatusHistoryService historyService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private EntityManager entityManager;

    private AppointmentService service;
    private DoctorProfile doctor;
    private PatientProfile patient;
    private User doctorUser;
    private User patientUser;
    private Specialist specialist;

    @BeforeEach
    void setUp() {
        service = new AppointmentService(
                appointmentRepository, patientProfileRepository, doctorProfileRepository, userRepository,
                availabilityService, historyService, notificationService,
                new CurrentUserService(), entityManager, CLOCK);
        doctor = org.mockito.Mockito.mock(DoctorProfile.class);
        patient = org.mockito.Mockito.mock(PatientProfile.class);
        doctorUser = org.mockito.Mockito.mock(User.class);
        patientUser = org.mockito.Mockito.mock(User.class);
        specialist = org.mockito.Mockito.mock(Specialist.class);

        org.mockito.Mockito.lenient().when(doctor.getId()).thenReturn(10L);
        org.mockito.Mockito.lenient().when(doctor.getUser()).thenReturn(doctorUser);
        org.mockito.Mockito.lenient().when(doctor.getSpecialist()).thenReturn(specialist);
        org.mockito.Mockito.lenient().when(doctor.isAcceptingAppointments()).thenReturn(true);
        org.mockito.Mockito.lenient().when(doctorUser.getId()).thenReturn(20L);
        org.mockito.Mockito.lenient().when(doctorUser.getRole()).thenReturn(UserRole.DOCTOR);
        org.mockito.Mockito.lenient().when(doctorUser.isActive()).thenReturn(true);
        org.mockito.Mockito.lenient().when(specialist.isActive()).thenReturn(true);
        org.mockito.Mockito.lenient().when(patient.getId()).thenReturn(30L);
        org.mockito.Mockito.lenient().when(patient.getUser()).thenReturn(patientUser);
        org.mockito.Mockito.lenient().when(patientUser.getId()).thenReturn(40L);
        org.mockito.Mockito.lenient().when(patientUser.getRole()).thenReturn(UserRole.PATIENT);
        org.mockito.Mockito.lenient().when(patientUser.isActive()).thenReturn(true);
        authenticate(40L, UserRole.PATIENT);

        org.mockito.Mockito.lenient().when(entityManager.find(
                DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(doctor);
        org.mockito.Mockito.lenient().when(userRepository.findById(40L)).thenReturn(Optional.of(patientUser));
        org.mockito.Mockito.lenient().when(patientProfileRepository.findByUser_Id(40L)).thenReturn(Optional.of(patient));
        org.mockito.Mockito.lenient().when(availabilityService.getSlotDurationForAppointment(10L, START, END)).thenReturn(30);
        org.mockito.Mockito.lenient().when(appointmentRepository.saveAndFlush(any(Appointment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void booksInTransactionAfterLockingDoctorAndCreatesHistoryAndNotifications() {
        when(appointmentRepository.countOverlappingPendingOrConfirmedAppointments(10L, START, END))
                .thenReturn(0L);

        AppointmentDtos.Response response = service.book(
                40L, new AppointmentDtos.BookRequest(10L, START, END, "Checkup", null));

        assertEquals(AppointmentStatus.PENDING, response.status());
        InOrder order = inOrder(entityManager, appointmentRepository);
        order.verify(entityManager).find(DoctorProfile.class, 10L, LockModeType.PESSIMISTIC_WRITE);
        order.verify(appointmentRepository)
                .countOverlappingPendingOrConfirmedAppointments(10L, START, END);
        verify(historyService).recordStatusChange(
                any(Appointment.class), eq(null), eq(AppointmentStatus.PENDING), eq(40L), any());
        ArgumentCaptor<NotificationDtos.CreateRequest> requests =
                ArgumentCaptor.forClass(NotificationDtos.CreateRequest.class);
        verify(notificationService, org.mockito.Mockito.times(2)).create(requests.capture());
        assertEquals(List.of(40L, 20L), requests.getAllValues().stream()
                .map(NotificationDtos.CreateRequest::userId)
                .toList());
        assertEquals(List.of("APPOINTMENT_BOOKED", "APPOINTMENT_BOOKED"), requests.getAllValues().stream()
                .map(NotificationDtos.CreateRequest::notificationType)
                .toList());
    }

    @Test
    void administratorBookingUsesAdminAsTheRecordedActor() {
        authenticate(99L, UserRole.ADMIN);
        when(appointmentRepository.countOverlappingPendingOrConfirmedAppointments(10L, START, END))
                .thenReturn(0L);

        service.book(40L, new AppointmentDtos.BookRequest(10L, START, END, "Checkup", null));

        verify(historyService).recordStatusChange(
                any(Appointment.class), eq(null), eq(AppointmentStatus.PENDING), eq(99L), any());
    }

    @Test
    void rejectsOverlappingBookingBeforePersisting() {
        when(appointmentRepository.countOverlappingPendingOrConfirmedAppointments(10L, START, END))
                .thenReturn(1L);

        assertThrows(BusinessRuleException.class, () -> service.book(
                40L, new AppointmentDtos.BookRequest(10L, START, END, "Checkup", null)));
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void rejectsBookingInThePastBeforeCheckingAvailability() {
        LocalDateTime pastStart = START.minusDays(1);
        LocalDateTime pastEnd = pastStart.plusMinutes(30);

        assertThrows(BusinessRuleException.class, () -> service.book(
                40L, new AppointmentDtos.BookRequest(10L, pastStart, pastEnd, "Checkup", null)));
        verify(availabilityService, never()).getSlotDurationForAppointment(10L, pastStart, pastEnd);
        verify(appointmentRepository, never())
                .countOverlappingPendingOrConfirmedAppointments(10L, pastStart, pastEnd);
    }

    @Test
    void onlyAllowsConfiguredStatusTransitionsAndRecordsSuccessfulChange() {
        authenticate(20L, UserRole.DOCTOR);
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStartAt(START);
        appointment.setEndAt(END);
        appointment.setStatus(AppointmentStatus.PENDING);
        when(appointmentRepository.findById(50L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(20L)).thenReturn(Optional.of(doctorUser));

        AppointmentDtos.Response response = service.confirm(50L, 20L);

        assertEquals(AppointmentStatus.CONFIRMED, response.status());
        verify(historyService).recordStatusChange(
                appointment, AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED, 20L, null);
        ArgumentCaptor<NotificationDtos.CreateRequest> request =
                ArgumentCaptor.forClass(NotificationDtos.CreateRequest.class);
        verify(notificationService).create(request.capture());
        assertEquals(40L, request.getValue().userId());
        assertEquals("Appointment confirmed", request.getValue().title());
    }

    @Test
    void rejectsInvalidTerminalStatusTransition() {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStatus(AppointmentStatus.PENDING);
        when(appointmentRepository.findById(50L)).thenReturn(Optional.of(appointment));

        authenticate(20L, UserRole.DOCTOR);
        assertThrows(BusinessRuleException.class, () -> service.complete(50L, 20L));
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void administratorCannotOverrideAppointmentStatusDecisions() {
        authenticate(99L, UserRole.ADMIN);
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStatus(AppointmentStatus.PENDING);
        when(appointmentRepository.findById(53L)).thenReturn(Optional.of(appointment));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.confirm(53L, 99L));
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void doctorCanRejectPendingAppointmentWithReasonAndHistory() {
        authenticate(20L, UserRole.DOCTOR);
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStartAt(START);
        appointment.setEndAt(END);
        appointment.setStatus(AppointmentStatus.PENDING);
        when(appointmentRepository.findById(51L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(20L)).thenReturn(Optional.of(doctorUser));

        AppointmentDtos.Response response = service.rejectForCurrentDoctor(51L, "Unavailable that day.");

        assertEquals(AppointmentStatus.REJECTED, response.status());
        assertEquals("Unavailable that day.", response.rejectionReason());
        verify(historyService).recordStatusChange(
                appointment, AppointmentStatus.PENDING, AppointmentStatus.REJECTED,
                20L, "Unavailable that day.");
        ArgumentCaptor<NotificationDtos.CreateRequest> request =
                ArgumentCaptor.forClass(NotificationDtos.CreateRequest.class);
        verify(notificationService).create(request.capture());
        assertEquals(40L, request.getValue().userId());
        assertEquals("Appointment rejected", request.getValue().title());
    }

    @Test
    void doctorCanCompleteConfirmedAppointment() {
        authenticate(20L, UserRole.DOCTOR);
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStartAt(START);
        appointment.setEndAt(END);
        appointment.setStatus(AppointmentStatus.CONFIRMED);
        when(appointmentRepository.findById(52L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(20L)).thenReturn(Optional.of(doctorUser));

        AppointmentDtos.Response response = service.completeForCurrentDoctor(52L);

        assertEquals(AppointmentStatus.COMPLETED, response.status());
        verify(historyService).recordStatusChange(
                appointment, AppointmentStatus.CONFIRMED, AppointmentStatus.COMPLETED, 20L, null);
        ArgumentCaptor<NotificationDtos.CreateRequest> request =
                ArgumentCaptor.forClass(NotificationDtos.CreateRequest.class);
        verify(notificationService).create(request.capture());
        assertEquals(40L, request.getValue().userId());
        assertEquals("Appointment completed", request.getValue().title());
    }

    @Test
    void rejectsAppointmentDateRangeBeforeQueryingRepository() {
        authenticate(20L, UserRole.DOCTOR);
        when(doctorProfileRepository.findByUser_Id(20L)).thenReturn(Optional.of(doctor));

        assertThrows(BusinessRuleException.class, () -> service.getDoctorAppointments(
                null, END, START, Pageable.unpaged()));
        verify(appointmentRepository, never()).findForAdmin(any(), any(), any(), any(), any(), any());
    }

    @Test
    void patientAppointmentSearchAppliesStatusAndInclusiveDateRangeToOwnProfile() {
        LocalDate from = LocalDate.of(2027, 1, 4);
        LocalDate to = LocalDate.of(2027, 1, 6);
        Pageable pageable = Pageable.unpaged();
        when(appointmentRepository.findForPatient(
                30L, AppointmentStatus.PENDING, from.atStartOfDay(),
                to.plusDays(1).atStartOfDay(), pageable))
                .thenReturn(Page.empty());

        Page<com.mediconnect.dto.PatientDtos.AppointmentResponse> response =
                service.getCurrentPatientAppointments(AppointmentStatus.PENDING, from, to, pageable);

        assertEquals(0, response.getTotalElements());
        verify(appointmentRepository).findForPatient(
                30L, AppointmentStatus.PENDING, from.atStartOfDay(),
                to.plusDays(1).atStartOfDay(), pageable);
    }

    @Test
    void patientDashboardUsesOwnCountsAndRecentAppointmentQuery() {
        when(patient.getFullName()).thenReturn("Patient Name");
        when(appointmentRepository.findUpcomingForPatient(eq(30L), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(appointmentRepository.findTop5ByPatient_IdOrderByCreatedAtDescIdDesc(30L)).thenReturn(List.of());
        when(appointmentRepository.countByPatient_IdAndStatus(30L, AppointmentStatus.PENDING)).thenReturn(2L);
        when(appointmentRepository.countByPatient_IdAndStatus(30L, AppointmentStatus.CONFIRMED)).thenReturn(3L);
        when(appointmentRepository.countByPatient_IdAndStatus(30L, AppointmentStatus.COMPLETED)).thenReturn(4L);

        var response = service.getPatientDashboard();

        assertEquals("Welcome, Patient Name", response.welcomeMessage());
        assertEquals(2L, response.pendingAppointments());
        assertEquals(3L, response.confirmedAppointments());
        assertEquals(4L, response.completedAppointments());
        assertEquals(true, response.canBookAppointments());
        assertEquals(List.of(), response.recentAppointments());
    }

    @Test
    void patientAppointmentSearchRejectsReversedDateRange() {
        assertThrows(BusinessRuleException.class, () -> service.getCurrentPatientAppointments(
                null, LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 4), Pageable.unpaged()));
        verify(appointmentRepository, never()).findForPatient(any(), any(), any(), any(), any());
    }

    @Test
    void cancellationChangesStatusAndPersistsReason() {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setStartAt(START);
        appointment.setEndAt(END);
        appointment.setStatus(AppointmentStatus.CONFIRMED);
        when(userRepository.findById(40L)).thenReturn(Optional.of(patientUser));
        when(appointmentRepository.findById(50L)).thenReturn(Optional.of(appointment));

        AppointmentDtos.Response response = service.cancel(50L, 40L, "Patient request");

        assertEquals(AppointmentStatus.CANCELLED, response.status());
        assertEquals("Patient request", response.cancellationReason());
        ArgumentCaptor<NotificationDtos.CreateRequest> request =
                ArgumentCaptor.forClass(NotificationDtos.CreateRequest.class);
        verify(notificationService).create(request.capture());
        assertEquals(20L, request.getValue().userId());
        assertEquals("Appointment cancelled", request.getValue().title());
    }

    @Test
    void blocksPatientFromReadingOrChangingAnotherPatientsAppointment() {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        PatientProfile otherPatient = org.mockito.Mockito.mock(PatientProfile.class);
        User otherPatientUser = org.mockito.Mockito.mock(User.class);
        when(otherPatient.getUser()).thenReturn(otherPatientUser);
        when(otherPatientUser.getId()).thenReturn(41L);
        appointment.setPatient(otherPatient);
        appointment.setStatus(AppointmentStatus.PENDING);
        when(appointmentRepository.findById(50L)).thenReturn(Optional.of(appointment));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getById(50L));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.cancel(50L, 40L, "Not my appointment"));
    }

    @Test
    void patientCannotReadAnotherPatientsAppointmentThroughPatientDetailOperation() {
        PatientProfile otherPatient = org.mockito.Mockito.mock(PatientProfile.class);
        User otherPatientUser = org.mockito.Mockito.mock(User.class);
        when(otherPatient.getUser()).thenReturn(otherPatientUser);
        when(otherPatientUser.getId()).thenReturn(41L);
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(otherPatient);
        when(appointmentRepository.findWithParticipantsById(50L)).thenReturn(Optional.of(appointment));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getCurrentPatientAppointment(50L));
    }

    @Test
    void administratorCanQueryAcrossAppointments() {
        authenticate(99L, UserRole.ADMIN);
        when(appointmentRepository.findByStatusOrderByStartAtAsc(
                org.mockito.ArgumentMatchers.eq(AppointmentStatus.PENDING),
                org.mockito.ArgumentMatchers.any(Pageable.class)))
                .thenReturn(Page.empty());

        assertEquals(0, service.getByStatus(AppointmentStatus.PENDING, Pageable.unpaged()).getTotalElements());
    }

    @Test
    void doctorDashboardUsesDoctorScopedCountsAndRecentAppointments() {
        authenticate(20L, UserRole.DOCTOR);
        when(doctorProfileRepository.findByUser_Id(20L)).thenReturn(Optional.of(doctor));
        when(appointmentRepository.countByDoctor_Id(10L)).thenReturn(12L);
        when(appointmentRepository.countByDoctor_IdAndStatus(10L, AppointmentStatus.PENDING)).thenReturn(3L);
        when(appointmentRepository.countByDoctor_IdAndStatus(10L, AppointmentStatus.CONFIRMED)).thenReturn(4L);
        when(appointmentRepository.countByDoctor_IdAndStatus(10L, AppointmentStatus.COMPLETED)).thenReturn(5L);
        when(appointmentRepository.countByDoctor_IdAndStartAtGreaterThanEqualAndStartAtLessThan(
                eq(10L), any(LocalDateTime.class), any(LocalDateTime.class))).thenReturn(2L);
        when(appointmentRepository.countUpcomingForDoctor(eq(10L), any(LocalDateTime.class))).thenReturn(6L);
        when(appointmentRepository.findTop5ByDoctor_IdOrderByCreatedAtDescIdDesc(10L)).thenReturn(List.of());

        var response = service.getDoctorDashboard();

        assertEquals(12L, response.totalAppointments());
        assertEquals(3L, response.pendingAppointments());
        assertEquals(4L, response.confirmedAppointments());
        assertEquals(5L, response.completedAppointments());
        assertEquals(2L, response.todayAppointments());
        assertEquals(6L, response.upcomingAppointments());
        assertEquals(List.of(), response.recentAppointments());
    }

    @Test
    void doctorAppointmentSearchAppliesStatusAndDateFiltersToOnlyCurrentDoctor() {
        authenticate(20L, UserRole.DOCTOR);
        when(doctorProfileRepository.findByUser_Id(20L)).thenReturn(Optional.of(doctor));
        LocalDateTime from = START.minusDays(1);
        LocalDateTime to = END.plusDays(2);
        Pageable pageable = Pageable.unpaged();
        when(appointmentRepository.findForAdmin(
                AppointmentStatus.PENDING, from, to, 10L, null, pageable))
                .thenReturn(Page.empty());

        Page<AppointmentDtos.DoctorViewResponse> result = service.getDoctorAppointments(
                AppointmentStatus.PENDING, from, to, pageable);

        assertEquals(0, result.getTotalElements());
        verify(appointmentRepository).findForAdmin(
                AppointmentStatus.PENDING, from, to, 10L, null, pageable);
    }

    @Test
    void doctorCannotViewAnAppointmentAssignedToAnotherDoctor() {
        authenticate(20L, UserRole.DOCTOR);
        User otherUser = org.mockito.Mockito.mock(User.class);
        when(otherUser.getId()).thenReturn(21L);
        DoctorProfile otherDoctor = org.mockito.Mockito.mock(DoctorProfile.class);
        when(otherDoctor.getUser()).thenReturn(otherUser);
        Appointment appointment = new Appointment();
        appointment.setDoctor(otherDoctor);
        when(appointmentRepository.findWithParticipantsById(50L)).thenReturn(Optional.of(appointment));

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getDoctorAppointment(50L));
    }

    private static void authenticate(Long userId, UserRole role) {
        AuthenticatedUser principal = new AuthenticatedUser(userId, role.name().toLowerCase() + "@example.test", role);
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                principal, null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_" + role.name())));
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
    }
}
