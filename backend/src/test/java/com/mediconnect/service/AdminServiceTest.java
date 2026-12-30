package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.AdminDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.dto.UserDtos;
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
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.hibernate.exception.ConstraintViolationException;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private DoctorProfileRepository doctorProfileRepository;
    @Mock
    private PatientProfileRepository patientProfileRepository;
    @Mock
    private SpecialistRepository specialistRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private DoctorService doctorService;
    @Mock
    private PatientService patientService;
    @Mock
    private UserService userService;
    @Mock
    private SpecialistService specialistService;

    private AdminService adminService;

    @BeforeEach
    void setUp() {
        adminService = new AdminService(
                new CurrentUserService(),
                userRepository,
                doctorProfileRepository,
                patientProfileRepository,
                specialistRepository,
                appointmentRepository,
                passwordEncoder,
                doctorService,
                patientService,
                userService,
                specialistService);
    }

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void dashboardCountsProfilesAndIncludesZeroCountsForEveryStatus() {
        authenticate(UserRole.ADMIN);
        when(doctorProfileRepository.count()).thenReturn(2L);
        when(patientProfileRepository.count()).thenReturn(5L);
        when(specialistRepository.count()).thenReturn(3L);
        when(appointmentRepository.count()).thenReturn(9L);
        when(appointmentRepository.countByStatus(any(AppointmentStatus.class))).thenAnswer(invocation ->
                invocation.getArgument(0) == AppointmentStatus.CONFIRMED ? 4L : 0L);
        when(appointmentRepository.findTop5ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of());

        AdminDtos.DashboardResponse dashboard = adminService.getDashboard();

        assertEquals(2L, dashboard.totalDoctors());
        assertEquals(5L, dashboard.totalPatients());
        assertEquals(3L, dashboard.totalSpecialists());
        assertEquals(9L, dashboard.totalAppointments());
        assertEquals(List.of(AppointmentStatus.values()).size(), dashboard.appointmentsByStatus().size());
        assertEquals(0, dashboard.recentAppointments().size());
        assertEquals(4L, dashboard.appointmentsByStatus().stream()
                .filter(row -> row.status() == AppointmentStatus.CONFIRMED)
                .findFirst().orElseThrow().count());
    }

    @Test
    void dashboardIncludesRecentAppointmentSummaries() {
        authenticate(UserRole.ADMIN);
        Appointment appointment = org.mockito.Mockito.mock(Appointment.class);
        PatientProfile patient = org.mockito.Mockito.mock(PatientProfile.class);
        DoctorProfile doctor = org.mockito.Mockito.mock(DoctorProfile.class);
        Specialist specialist = org.mockito.Mockito.mock(Specialist.class);
        LocalDateTime startAt = LocalDateTime.parse("2027-05-01T10:00:00");
        LocalDateTime endAt = LocalDateTime.parse("2027-05-01T10:30:00");
        when(appointmentRepository.findTop5ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(appointment));
        when(appointment.getId()).thenReturn(14L);
        when(appointment.getPatient()).thenReturn(patient);
        when(appointment.getDoctor()).thenReturn(doctor);
        when(appointment.getStartAt()).thenReturn(startAt);
        when(appointment.getEndAt()).thenReturn(endAt);
        when(appointment.getStatus()).thenReturn(AppointmentStatus.CONFIRMED);
        when(patient.getFullName()).thenReturn("Patient Name");
        when(doctor.getFullName()).thenReturn("Doctor Name");
        when(doctor.getSpecialist()).thenReturn(specialist);
        when(specialist.getName()).thenReturn("Cardiology");

        AdminDtos.DashboardResponse dashboard = adminService.getDashboard();

        assertEquals(new AdminDtos.RecentAppointmentResponse(
                14L, "Patient Name", "Doctor Name", "Cardiology", startAt, endAt,
                AppointmentStatus.CONFIRMED), dashboard.recentAppointments().get(0));
    }

    @Test
    void doctorCreationHashesPasswordAndReturnsOnlySafeAccountData() {
        authenticate(UserRole.ADMIN);
        when(userRepository.existsByEmail("doctor@example.com")).thenReturn(false);
        when(passwordEncoder.encode("long-enough-password")).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 8L);
            return user;
        });
        when(doctorService.createProfile(8L,
                new DoctorDtos.CreateProfileRequest(3L, "Doctor Name", "555-0101", "MD", 4,
                        null, null, null)))
                .thenReturn(new DoctorDtos.ProfileResponse(5L, 8L, 3L, "Cardiology", "Doctor Name",
                        "555-0101", "MD", 4, null, null, null, true, null, null));

        AdminDtos.DoctorResponse response = adminService.createDoctor(new AdminDtos.CreateDoctorRequest(
                " DOCTOR@Example.com ",
                "long-enough-password",
                new DoctorDtos.CreateProfileRequest(3L, "Doctor Name", "555-0101", "MD", 4,
                        null, null, null)));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertEquals("doctor@example.com", userCaptor.getValue().getEmail());
        assertEquals("bcrypt-hash", userCaptor.getValue().getPasswordHash());
        assertEquals(UserRole.DOCTOR, response.account().role());
        assertEquals("doctor@example.com", response.account().email());
        org.junit.jupiter.api.Assertions.assertFalse(
                List.of(response.account().getClass().getRecordComponents()).stream()
                        .anyMatch(component -> component.getName().toLowerCase().contains("password")));
    }

    @Test
    void rejectsNonAdminAndInvalidAppointmentRangeBeforeQuerying() {
        authenticate(UserRole.DOCTOR);
        assertThrows(AccessDeniedException.class, adminService::getDashboard);

        authenticate(UserRole.ADMIN);
        assertThrows(BusinessRuleException.class, () -> adminService.getAppointments(
                null,
                java.time.LocalDateTime.parse("2027-01-02T10:00:00"),
                java.time.LocalDateTime.parse("2027-01-01T10:00:00"),
                org.springframework.data.domain.PageRequest.of(0, 20)));
        verify(appointmentRepository, never()).findForAdmin(any(), any(), any(), any(), any(), any());
    }

    @Test
    void doctorAndPatientSearchesNormalizeInputAndUseAllRecordFilters() {
        authenticate(UserRole.ADMIN);
        var pageable = PageRequest.of(0, 10);
        when(doctorProfileRepository.searchForAdmin("Dr Smith", 3L, pageable))
                .thenReturn(Page.empty(pageable));
        when(patientProfileRepository.searchForAdmin("Sam Patient", "sam@example.com", pageable))
                .thenReturn(Page.empty(pageable));

        adminService.getDoctors(" Dr Smith ", 3L, pageable);
        adminService.getPatients(" Sam Patient ", " SAM@Example.com ", pageable);

        verify(doctorProfileRepository).searchForAdmin("Dr Smith", 3L, pageable);
        verify(patientProfileRepository).searchForAdmin("Sam Patient", "sam@example.com", pageable);
    }

    @Test
    void specialistManagementAndPatientHistoryRequireAdminAndUseProfileIds() {
        authenticate(UserRole.ADMIN);
        var pageable = PageRequest.of(0, 10);
        when(specialistService.getById(3L))
                .thenReturn(new SpecialistDtos.Response(3L, "Cardiology", null, true, null, null));
        when(doctorProfileRepository.searchForAdmin(null, 3L, pageable)).thenReturn(Page.empty(pageable));
        PatientProfile patient = org.mockito.Mockito.mock(PatientProfile.class);
        when(patientProfileRepository.findWithAccountById(8L)).thenReturn(java.util.Optional.of(patient));
        when(appointmentRepository.findByPatient_IdOrderByStartAtDesc(8L, pageable))
                .thenReturn(Page.empty(pageable));

        assertEquals(0, adminService.getDoctorsBySpecialist(3L, pageable).getTotalElements());
        assertEquals(0, adminService.getPatientAppointments(8L, pageable).getTotalElements());

        verify(doctorProfileRepository).searchForAdmin(null, 3L, pageable);
        verify(appointmentRepository).findByPatient_IdOrderByStartAtDesc(8L, pageable);
    }

    @Test
    void patientAndSpecialistAccountStatusChangesDelegateAfterAdminCheck() {
        authenticate(UserRole.ADMIN);
        PatientProfile profile = org.mockito.Mockito.mock(PatientProfile.class);
        User user = org.mockito.Mockito.mock(User.class);
        when(profile.getUser()).thenReturn(user);
        when(user.getId()).thenReturn(45L);
        when(patientProfileRepository.findWithAccountById(12L)).thenReturn(java.util.Optional.of(profile));
        when(userService.activate(45L))
                .thenReturn(new UserDtos.Response(45L, "patient@example.com", UserRole.PATIENT,
                        true, null, null));
        when(userService.deactivate(45L))
                .thenReturn(new UserDtos.Response(45L, "patient@example.com", UserRole.PATIENT,
                        false, null, null));
        when(specialistService.activate(9L))
                .thenReturn(new SpecialistDtos.Response(9L, "Neurology", null, true, null, null));
        when(specialistService.deactivate(9L))
                .thenReturn(new SpecialistDtos.Response(9L, "Neurology", null, false, null, null));

        AdminDtos.PatientResponse patientResponse = adminService.setPatientActive(
                12L, new AdminDtos.AccountStatusRequest(false));
        AdminDtos.PatientResponse activePatientResponse = adminService.setPatientActive(
                12L, new AdminDtos.AccountStatusRequest(true));
        SpecialistDtos.Response specialistResponse = adminService.setSpecialistActive(
                9L, new AdminDtos.AccountStatusRequest(true));
        SpecialistDtos.Response inactiveSpecialistResponse = adminService.setSpecialistActive(
                9L, new AdminDtos.AccountStatusRequest(false));

        assertFalse(patientResponse.account().active());
        assertTrue(activePatientResponse.account().active());
        assertTrue(specialistResponse.active());
        assertFalse(inactiveSpecialistResponse.active());
        verify(userService).deactivate(45L);
        verify(userService).activate(45L);
        verify(specialistService).activate(9L);
        verify(specialistService).deactivate(9L);
    }

    @Test
    void appointmentFiltersArePassedTogetherAndInvalidIdsAreRejected() {
        authenticate(UserRole.ADMIN);
        var pageable = PageRequest.of(0, 10);
        LocalDateTime from = LocalDateTime.parse("2027-03-01T00:00:00");
        LocalDateTime to = LocalDateTime.parse("2027-03-31T23:59:59");
        when(appointmentRepository.findForAdmin(
                AppointmentStatus.PENDING, from, to, 4L, 7L, pageable)).thenReturn(Page.empty(pageable));

        adminService.getAppointments(AppointmentStatus.PENDING, from, to, 4L, 7L, pageable);

        verify(appointmentRepository).findForAdmin(
                AppointmentStatus.PENDING, from, to, 4L, 7L, pageable);
        assertThrows(BusinessRuleException.class,
                () -> adminService.getAppointments(null, null, null, 0L, null, pageable));
    }

    @Test
    void everyNewManagementOperationRejectsNonAdminsBeforeRepositoryAccess() {
        authenticate(UserRole.PATIENT);
        var pageable = PageRequest.of(0, 10);
        var status = new AdminDtos.AccountStatusRequest(true);

        assertThrows(AccessDeniedException.class, () -> adminService.getDoctors("name", null, pageable));
        assertThrows(AccessDeniedException.class, () -> adminService.getDoctorsBySpecialist(3L, pageable));
        assertThrows(AccessDeniedException.class, () -> adminService.getPatients("name", "email", pageable));
        assertThrows(AccessDeniedException.class, () -> adminService.setPatientActive(4L, status));
        assertThrows(AccessDeniedException.class, () -> adminService.setSpecialistActive(3L, status));
        assertThrows(AccessDeniedException.class, () -> adminService.getPatientAppointments(4L, pageable));
        assertThrows(AccessDeniedException.class,
                () -> adminService.getAppointments(null, null, null, 3L, 4L, pageable));

        verifyNoInteractions(doctorProfileRepository, patientProfileRepository, appointmentRepository,
                specialistService, userService);
    }

    @Test
    void doctorCreationMapsOnlyEmailUniqueConstraintToConflict() {
        authenticate(UserRole.ADMIN);
        when(userRepository.existsByEmail("doctor@example.com")).thenReturn(false);
        when(passwordEncoder.encode("long-enough-password")).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(constraintViolation("uq_users_email"));

        assertThrows(ConflictException.class, () -> adminService.createDoctor(doctorRequest()));
        verify(doctorService, never()).createProfile(any(), any());
    }

    @Test
    void doctorCreationPropagatesUnrelatedDatabaseConstraints() {
        authenticate(UserRole.ADMIN);
        DataIntegrityViolationException databaseFailure = constraintViolation("uq_unrelated");
        when(userRepository.existsByEmail("doctor@example.com")).thenReturn(false);
        when(passwordEncoder.encode("long-enough-password")).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(databaseFailure);

        assertSame(databaseFailure, assertThrows(DataIntegrityViolationException.class,
                () -> adminService.createDoctor(doctorRequest())));
    }

    private static AdminDtos.CreateDoctorRequest doctorRequest() {
        return new AdminDtos.CreateDoctorRequest(
                "doctor@example.com",
                "long-enough-password",
                new DoctorDtos.CreateProfileRequest(3L, "Doctor Name", "555-0101", "MD", 4,
                        null, null, null));
    }

    private static DataIntegrityViolationException constraintViolation(String constraintName) {
        return new DataIntegrityViolationException(
                "Database constraint violation",
                new ConstraintViolationException("Database constraint violation", new SQLException(), constraintName));
    }

    private static void authenticate(UserRole role) {
        AuthenticatedUser principal = new AuthenticatedUser(7L, "admin@example.test", role);
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                principal, null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_" + role.name())));
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
    }
}
