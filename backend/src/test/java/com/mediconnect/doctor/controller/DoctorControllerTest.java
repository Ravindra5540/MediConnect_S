package com.mediconnect.doctor.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Optional;

import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.config.TimeConfiguration;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.AvailabilityDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.JwtAuthenticationFilter;
import com.mediconnect.service.AppointmentService;
import com.mediconnect.service.DoctorAvailabilityService;
import com.mediconnect.service.DoctorInstructionService;
import com.mediconnect.service.DoctorService;
import com.mediconnect.service.NotificationService;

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

@WebMvcTest(controllers = DoctorController.class, properties = {
        "security.jwt.secret=a-test-signing-key-with-at-least-32-bytes"
})
@Import({SecurityConfiguration.class, TimeConfiguration.class, JwtAuthenticationFilter.class,
        DoctorExceptionHandler.class})
class DoctorControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtEncoder jwtEncoder;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private DoctorService doctorService;
    @MockitoBean
    private DoctorAvailabilityService availabilityService;
    @MockitoBean
    private AppointmentService appointmentService;
    @MockitoBean
    private DoctorInstructionService instructionService;
    @MockitoBean
    private NotificationService notificationService;

    @Test
    void profileEndpointRequiresDoctorRole() throws Exception {
        mockMvc.perform(get("/api/doctor/profile"))
                .andExpect(status().isUnauthorized());

        User patient = user(UserRole.PATIENT, 12L);
        when(userRepository.findById(12L)).thenReturn(Optional.of(patient));
        mockMvc.perform(get("/api/doctor/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 12L)))
                .andExpect(status().isForbidden());

        User doctor = user(UserRole.DOCTOR, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(doctor));
        when(doctorService.getCurrentProfile()).thenReturn(profile());
        mockMvc.perform(get("/api/doctor/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 13L)))
                .andExpect(status().isOk());
    }

    @Test
    void notificationEndpointsRequireDoctorAndUseCurrentUserScopedOperations() throws Exception {
        mockMvc.perform(get("/api/doctor/notifications"))
                .andExpect(status().isUnauthorized());

        User patient = user(UserRole.PATIENT, 12L);
        when(userRepository.findById(12L)).thenReturn(Optional.of(patient));
        mockMvc.perform(get("/api/doctor/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.PATIENT, 12L)))
                .andExpect(status().isForbidden());

        User doctor = user(UserRole.DOCTOR, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(doctor));
        when(notificationService.getCurrentNotifications(any())).thenReturn(Page.empty());
        when(notificationService.getCurrentUnreadNotifications(any())).thenReturn(Page.empty());
        when(notificationService.markCurrentNotificationAsRead(9L))
                .thenReturn(new NotificationDtos.Response(
                        9L, 13L, "APPOINTMENT_STATUS_CHANGED", "Appointment", "Updated",
                        22L, true, Instant.now(), Instant.now()));
        when(notificationService.markCurrentNotificationsAsRead()).thenReturn(1);
        String doctorToken = token(UserRole.DOCTOR, 13L);

        mockMvc.perform(get("/api/doctor/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/doctor/notifications/unread")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/doctor/notifications/9/read")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/doctor/notifications/read-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doctorToken))
                .andExpect(status().isOk());

        verify(notificationService).getCurrentNotifications(any());
        verify(notificationService).getCurrentUnreadNotifications(any());
        verify(notificationService).markCurrentNotificationAsRead(9L);
        verify(notificationService).markCurrentNotificationsAsRead();
    }

    @Test
    void profileUpdateUsesSelfServiceAndRejectsInvalidInput() throws Exception {
        User doctor = user(UserRole.DOCTOR, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(doctor));
        when(doctorService.updateCurrentProfile(any(DoctorDtos.SelfUpdateProfileRequest.class)))
                .thenReturn(profile());

        mockMvc.perform(put("/api/doctor/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Dr Example","phone":"555-0101","qualification":"MD",
                                 "experienceYears":8,"consultationFee":75.00,"bio":"Clinic hours",
                                 "profileImageUrl":"https://example.test/doctor.png"}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/doctor/profile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"","phone":"555-0101","qualification":"MD","experienceYears":8}
                                """))
                .andExpect(status().isBadRequest());
        verify(doctorService, times(1))
                .updateCurrentProfile(any(DoctorDtos.SelfUpdateProfileRequest.class));
    }

    @Test
    void rejectionRequiresAValidatedReason() throws Exception {
        User doctor = user(UserRole.DOCTOR, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(doctor));

        mockMvc.perform(post("/api/doctor/appointments/50/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        verify(appointmentService, never()).rejectForCurrentDoctor(any(), any());
    }

    @Test
    void availabilityRequestValidatesWeekdayBeforeCallingService() throws Exception {
        User doctor = user(UserRole.DOCTOR, 13L);
        when(userRepository.findById(13L)).thenReturn(Optional.of(doctor));

        mockMvc.perform(post("/api/doctor/availability")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR, 13L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dayOfWeek":8,"startTime":"09:00","endTime":"12:00",
                                 "slotDurationMinutes":30}
                                """))
                .andExpect(status().isBadRequest());
        verify(availabilityService, never())
                .createWeeklyAvailability(any(), any(AvailabilityDtos.ScheduleRequest.class));
    }

    private DoctorDtos.ProfileResponse profile() {
        return new DoctorDtos.ProfileResponse(
                5L, 13L, 2L, "Cardiology", "Dr Example", "555-0101",
                "MD", 8, null, null, null, true, Instant.now(), Instant.now());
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
