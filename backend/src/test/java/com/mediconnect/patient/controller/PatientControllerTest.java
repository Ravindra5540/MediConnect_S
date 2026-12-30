package com.mediconnect.patient.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.config.TimeConfiguration;
import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.dto.AuthDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.JwtAuthenticationFilter;
import com.mediconnect.service.AppointmentService;
import com.mediconnect.service.AuthenticationService;
import com.mediconnect.service.DoctorAvailabilityService;
import com.mediconnect.service.DoctorInstructionService;
import com.mediconnect.service.NotificationService;
import com.mediconnect.service.PatientService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PatientController.class, properties = {
        "security.jwt.secret=a-test-signing-key-with-at-least-32-bytes"
})
@Import({SecurityConfiguration.class, TimeConfiguration.class, JwtAuthenticationFilter.class,
        PatientExceptionHandler.class})
class PatientControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtEncoder jwtEncoder;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private PatientService patientService;
    @MockitoBean
    private AppointmentService appointmentService;
    @MockitoBean
    private DoctorAvailabilityService availabilityService;
    @MockitoBean
    private DoctorInstructionService instructionService;
    @MockitoBean
    private NotificationService notificationService;
    @MockitoBean
    private AuthenticationService authenticationService;

    @Test
    void profileRouteRequiresPatientRoleAndReturnsNoAuthenticationFields() throws Exception {
        mockMvc.perform(get("/api/patient/profile"))
                .andExpect(status().isUnauthorized());

        User doctor = user(UserRole.DOCTOR, 12L);
        when(userRepository.findById(12L)).thenReturn(Optional.of(doctor));
        mockMvc.perform(get("/api/patient/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 12L)))
                .andExpect(status().isForbidden());
        verify(patientService, never()).getCurrentProfile();

        User patient = user(UserRole.PATIENT, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(patient));
        when(patientService.getCurrentProfile()).thenReturn(profile());
        mockMvc.perform(get("/api/patient/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 13L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("patient@example.test"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    @Test
    void invalidProfileUpdateIsRejectedBeforeServiceInvocation() throws Exception {
        User patient = user(UserRole.PATIENT, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(patient));

        mockMvc.perform(put("/api/patient/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":" ","phone":"555-0101","dateOfBirth":"2035-01-01"}
                                """))
                .andExpect(status().isBadRequest());
        verify(patientService, never()).updateCurrentProfile(any());
    }

    @Test
    void bookingUsesPatientScopedEndpointAndRequiresValidatedRequest() throws Exception {
        User patient = user(UserRole.PATIENT, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(patient));
        when(appointmentService.bookForCurrentPatient(any(AppointmentDtos.BookRequest.class)))
                .thenReturn(appointment());

        mockMvc.perform(post("/api/patient/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorId":5,"startAt":"2027-01-04T10:00:00",
                                 "endAt":"2027-01-04T10:30:00","reasonForVisit":"Consultation"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.doctor.fullName").value("Dr Example"));

        mockMvc.perform(post("/api/patient/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"doctorId":5,"startAt":"2027-01-04T10:00:00",
                                 "endAt":"2027-01-04T10:30:00","reasonForVisit":" "}
                                """))
                .andExpect(status().isBadRequest());
        verify(appointmentService, org.mockito.Mockito.times(1))
                .bookForCurrentPatient(any(AppointmentDtos.BookRequest.class));
    }

    @Test
    void passwordEndpointRequiresValidatedPatientRequest() throws Exception {
        User patient = user(UserRole.PATIENT, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(patient));

        mockMvc.perform(put("/api/patient/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"old-password","newPassword":"short"}
                                """))
                .andExpect(status().isBadRequest());
        verify(authenticationService, never()).changePatientPassword(any(AuthDtos.ChangePasswordRequest.class));
    }

    @Test
    void notificationEndpointsRemainAvailableOnlyToAuthenticatedPatients() throws Exception {
        mockMvc.perform(get("/api/patient/notifications"))
                .andExpect(status().isUnauthorized());

        User doctor = user(UserRole.DOCTOR, 12L);
        when(userRepository.findById(12L)).thenReturn(Optional.of(doctor));
        mockMvc.perform(get("/api/patient/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 12L)))
                .andExpect(status().isForbidden());

        User patient = user(UserRole.PATIENT, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(patient));
        when(notificationService.getCurrentNotifications(any())).thenReturn(Page.empty());
        when(notificationService.getCurrentUnreadNotifications(any())).thenReturn(Page.empty());
        when(notificationService.markCurrentNotificationAsRead(9L))
                .thenReturn(new NotificationDtos.Response(
                        9L, 13L, "APPOINTMENT_STATUS_CHANGED", "Appointment", "Updated",
                        22L, true, Instant.now(), Instant.now()));
        when(notificationService.markCurrentNotificationsAsRead()).thenReturn(2);
        String patientToken = token(UserRole.PATIENT, 13L);

        mockMvc.perform(get("/api/patient/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/patient/notifications/unread")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                                "/api/patient/notifications/9/read")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                                "/api/patient/notifications/read-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(2));

        verify(notificationService).getCurrentNotifications(any());
        verify(notificationService).getCurrentUnreadNotifications(any());
        verify(notificationService).markCurrentNotificationAsRead(9L);
        verify(notificationService).markCurrentNotificationsAsRead();
    }

    private PatientDtos.ProfileResponse profile() {
        return new PatientDtos.ProfileResponse(
                7L, 13L, "patient@example.test", "Patient Name", "555-0101",
                null, null, null, Instant.now(), Instant.now());
    }

    private PatientDtos.AppointmentResponse appointment() {
        return new PatientDtos.AppointmentResponse(
                20L,
                new PatientDtos.AppointmentDoctorSummary(
                        5L, "Dr Example", "MD", "Cardiology", null, null),
                LocalDateTime.of(2027, 1, 4, 10, 0),
                LocalDateTime.of(2027, 1, 4, 10, 30),
                AppointmentStatus.PENDING,
                "Consultation",
                null,
                null,
                null,
                Instant.now(),
                Instant.now());
    }

    private User user(UserRole role, Long id) {
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(role.name().toLowerCase() + "@example.test");
        when(user.getRole()).thenReturn(role);
        when(user.isActive()).thenReturn(true);
        return user;
    }

    private String token(UserRole role, Long userId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mediconnect")
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("email", role.name().toLowerCase() + "@example.test")
                .claim("role", role.name())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
