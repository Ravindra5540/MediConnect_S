package com.mediconnect.admin.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.config.TimeConfiguration;
import com.mediconnect.dto.AdminDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.JwtAuthenticationFilter;
import com.mediconnect.service.AdminService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
        }
        verifyNoInteractions(adminService);
    }

    @Test
    void adminCanAccessDashboardAndInvalidDoctorRegistrationIsRejected() throws Exception {
        User account = user(UserRole.ADMIN);
        when(userRepository.findById(userId(UserRole.ADMIN))).thenReturn(Optional.of(account));
        when(adminService.getDashboard()).thenReturn(new AdminDtos.DashboardResponse(
                1L, 2L, 3L, 4L,
                List.of(new AdminDtos.AppointmentStatusCount(AppointmentStatus.PENDING, 4L))));
        String adminToken = token(UserRole.ADMIN);

        mockMvc.perform(get("/api/admin/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDoctors").value(1))
                .andExpect(jsonPath("$.appointmentsByStatus[0].status").value("PENDING"));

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
