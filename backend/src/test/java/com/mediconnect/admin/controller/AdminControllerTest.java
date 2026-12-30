package com.mediconnect.admin.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.config.TimeConfiguration;
import com.mediconnect.dto.AdminDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.NotificationDtos;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.JwtAuthenticationFilter;
import com.mediconnect.service.AdminService;
import com.mediconnect.service.NotificationService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AdminController.class, properties = {
        "security.jwt.secret=a-test-signing-key-with-at-least-32-bytes"
})
@Import({SecurityConfiguration.class, TimeConfiguration.class, JwtAuthenticationFilter.class})
class AdminControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtEncoder jwtEncoder;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AdminService adminService;
    @MockitoBean
    private NotificationService notificationService;

    @Test
    void adminRoutesRejectAnonymousDoctorsAndPatients() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized());

        for (UserRole role : List.of(UserRole.DOCTOR, UserRole.PATIENT)) {
            User account = user(role);
            when(userRepository.findById(userId(role))).thenReturn(Optional.of(account));
            mockMvc.perform(get("/api/admin/dashboard")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(role)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/patients/14/appointments")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(role)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/admin/notifications")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(adminService);
        verifyNoInteractions(notificationService);
    }

    @Test
    void adminCanManageOnlyTheirOwnNotificationRoutes() throws Exception {
        User account = user(UserRole.ADMIN);
        when(userRepository.findById(userId(UserRole.ADMIN))).thenReturn(Optional.of(account));
        when(notificationService.getCurrentNotifications(any(Pageable.class))).thenReturn(Page.empty());
        when(notificationService.getCurrentUnreadNotifications(any(Pageable.class))).thenReturn(Page.empty());
        when(notificationService.markCurrentNotificationAsRead(9L))
                .thenReturn(new NotificationDtos.Response(
                        9L, userId(UserRole.ADMIN), "APPOINTMENT_STATUS_CHANGED", "Appointment", "Updated",
                        22L, true, Instant.now(), Instant.now()));
        when(notificationService.markCurrentNotificationsAsRead()).thenReturn(2);
        String adminToken = token(UserRole.ADMIN);

        mockMvc.perform(get("/api/admin/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/notifications/unread")
                        .param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/admin/notifications/9/read")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId(UserRole.ADMIN)));
        mockMvc.perform(patch("/api/admin/notifications/read-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(2));

        verify(notificationService).getCurrentNotifications(any(Pageable.class));
        verify(notificationService).getCurrentUnreadNotifications(any(Pageable.class));
        verify(notificationService).markCurrentNotificationAsRead(9L);
        verify(notificationService).markCurrentNotificationsAsRead();
    }

    @Test
    void adminCanAccessDashboardAndInvalidDoctorRegistrationIsRejected() throws Exception {
        User account = user(UserRole.ADMIN);
        when(userRepository.findById(userId(UserRole.ADMIN))).thenReturn(Optional.of(account));
        when(adminService.getDashboard()).thenReturn(new AdminDtos.DashboardResponse(
                1L, 2L, 3L, 4L,
                List.of(new AdminDtos.AppointmentStatusCount(AppointmentStatus.PENDING, 4L)),
                List.of()));
        String adminToken = token(UserRole.ADMIN);

        mockMvc.perform(get("/api/admin/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDoctors").value(1))
                .andExpect(jsonPath("$.appointmentsByStatus[0].status").value("PENDING"))
                .andExpect(jsonPath("$.recentAppointments").isArray());

        mockMvc.perform(post("/api/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"short","profile":null}
                                """))
                .andExpect(status().isBadRequest());
        verify(adminService, never()).createDoctor(any(AdminDtos.CreateDoctorRequest.class));

        when(adminService.createDoctor(any(AdminDtos.CreateDoctorRequest.class)))
                .thenReturn(new AdminDtos.DoctorResponse(
                        new UserDtos.Response(20L, "doctor@example.com", UserRole.DOCTOR, true, null, null),
                        new DoctorDtos.ProfileResponse(30L, 20L, 4L, "Cardiology", "Doctor Name",
                                "555-0101", "MD", 5, null, null, null, true, null, null)));
        mockMvc.perform(post("/api/admin/doctors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"doctor@example.com","password":"correct-horse-battery-staple",
                                 "profile":{"specialistId":4,"fullName":"Doctor Name","phone":"555-0101",
                                 "qualification":"MD","experienceYears":5}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.account.role").value("DOCTOR"));
        verify(adminService).createDoctor(any(AdminDtos.CreateDoctorRequest.class));

        when(adminService.createSpecialist(any(SpecialistDtos.Request.class)))
                .thenThrow(new ConflictException("A specialist with this name already exists."));
        mockMvc.perform(post("/api/admin/specialists")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cardiology"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("A specialist with this name already exists."));
    }

    @Test
    void adminCanUseSearchHistoryStatusAndAppointmentFilterEndpoints() throws Exception {
        User adminAccount = user(UserRole.ADMIN);
        when(userRepository.findById(userId(UserRole.ADMIN))).thenReturn(Optional.of(adminAccount));
        String adminToken = token(UserRole.ADMIN);
        when(adminService.getDoctors(eq("Smith"), eq(5L), any(Pageable.class))).thenReturn(Page.empty());
        when(adminService.getPatients(eq("Sam"), eq("sam@example.com"), any(Pageable.class)))
                .thenReturn(Page.empty());
        when(adminService.getDoctorsBySpecialist(eq(5L), any(Pageable.class))).thenReturn(Page.empty());
        when(adminService.getPatientAppointments(eq(12L), any(Pageable.class))).thenReturn(Page.empty());
        when(adminService.setPatientActive(eq(12L), any(AdminDtos.AccountStatusRequest.class)))
                .thenReturn(new AdminDtos.PatientResponse(
                        new UserDtos.Response(22L, "patient@example.com", UserRole.PATIENT, false, null, null),
                        null));
        when(adminService.setSpecialistActive(eq(5L), any(AdminDtos.AccountStatusRequest.class)))
                .thenReturn(new SpecialistDtos.Response(5L, "Cardiology", null, false, null, null));
        when(adminService.getAppointments(
                eq(AppointmentStatus.PENDING),
                eq(LocalDateTime.parse("2027-05-01T09:00:00")),
                eq(LocalDateTime.parse("2027-05-31T18:00:00")),
                eq(5L),
                eq(12L),
                any(Pageable.class))).thenReturn(Page.empty());
        when(adminService.updateDoctor(eq(30L), any(AdminDtos.UpdateDoctorRequest.class)))
                .thenReturn(new AdminDtos.DoctorResponse(
                        new UserDtos.Response(30L, "doctor@example.com", UserRole.DOCTOR, true, null, null),
                        new DoctorDtos.ProfileResponse(31L, 30L, 5L, "Cardiology", "Doctor Name",
                                "555-0101", "MD", 5, null, null, null, true, null, null)));

        mockMvc.perform(put("/api/admin/doctors/30")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"account":{"email":"doctor@example.com"},
                                 "profile":{"specialistId":5,"fullName":"Doctor Name","phone":"555-0101",
                                 "qualification":"MD","experienceYears":5}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.specialistId").value(5));
        mockMvc.perform(get("/api/admin/doctors")
                        .param("name", "Smith")
                        .param("specialistId", "5")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/patients")
                        .param("name", "Sam")
                        .param("email", "sam@example.com")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/specialists/5/doctors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/patients/12/appointments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/admin/patients/12/account-status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.active").value(false));
        mockMvc.perform(patch("/api/admin/patients/12/account-status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verify(adminService, times(1)).setPatientActive(
                eq(12L), any(AdminDtos.AccountStatusRequest.class));
        mockMvc.perform(patch("/api/admin/specialists/5/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/api/admin/appointments")
                        .param("status", "PENDING")
                        .param("from", "2027-05-01T09:00:00")
                        .param("to", "2027-05-31T18:00:00")
                        .param("doctorId", "5")
                        .param("patientId", "12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        verify(adminService).getDoctors(eq("Smith"), eq(5L), any(Pageable.class));
        org.mockito.ArgumentCaptor<AdminDtos.UpdateDoctorRequest> updateRequest =
                org.mockito.ArgumentCaptor.forClass(AdminDtos.UpdateDoctorRequest.class);
        verify(adminService).updateDoctor(eq(30L), updateRequest.capture());
        org.junit.jupiter.api.Assertions.assertEquals(5L, updateRequest.getValue().profile().specialistId());
        verify(adminService).getPatients(eq("Sam"), eq("sam@example.com"), any(Pageable.class));
        verify(adminService).getDoctorsBySpecialist(eq(5L), any(Pageable.class));
        verify(adminService).getPatientAppointments(eq(12L), any(Pageable.class));
        verify(adminService).getAppointments(
                eq(AppointmentStatus.PENDING),
                eq(LocalDateTime.parse("2027-05-01T09:00:00")),
                eq(LocalDateTime.parse("2027-05-31T18:00:00")),
                eq(5L), eq(12L), any(Pageable.class));
    }

    private User user(UserRole role) {
        User user = org.mockito.Mockito.mock(User.class);
        org.mockito.Mockito.when(user.getId()).thenReturn(userId(role));
        org.mockito.Mockito.when(user.getEmail()).thenReturn(role.name().toLowerCase() + "@example.com");
        org.mockito.Mockito.when(user.getRole()).thenReturn(role);
        org.mockito.Mockito.when(user.isActive()).thenReturn(true);
        return user;
    }

    private String token(UserRole role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mediconnect")
                .subject(Long.toString(userId(role)))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("email", role.name().toLowerCase() + "@example.com")
                .claim("role", role.name())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private static Long userId(UserRole role) {
        return switch (role) {
            case ADMIN -> 13L;
            case DOCTOR -> 12L;
            case PATIENT -> 14L;
        };
    }
}
