package com.mediconnect.security;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Optional;

import com.mediconnect.auth.controller.AuthController;
import com.mediconnect.config.SecurityConfiguration;
import com.mediconnect.config.TimeConfiguration;
import com.mediconnect.dto.AuthDtos;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.service.AuthenticationService;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = AuthController.class, properties = {
        "security.jwt.secret=a-test-signing-key-with-at-least-32-bytes"
})
@Import({SecurityConfiguration.class, TimeConfiguration.class, JwtAuthenticationFilter.class,
        SecurityAuthorizationTest.ProbeController.class})
class SecurityAuthorizationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtEncoder jwtEncoder;
    @MockitoBean
    private UserRepository userRepository;
    @MockitoBean
    private AuthenticationService authenticationService;

    @Test
    void adminRouteRequiresAdminRoleAndAnyAuthenticatedRouteRejectsAnonymousUsers() throws Exception {
        mockMvc.perform(get("/api/admin/probe"))
                .andExpect(status().isUnauthorized());

        User doctor = user(UserRole.DOCTOR);
        when(userRepository.findById(12L)).thenReturn(Optional.of(doctor));
        mockMvc.perform(get("/api/admin/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.DOCTOR)))
                .andExpect(status().isForbidden());

        User admin = user(UserRole.ADMIN);
        when(userRepository.findById(13L)).thenReturn(Optional.of(admin));
        mockMvc.perform(get("/api/admin/probe")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(UserRole.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void loginAndPatientRegistrationArePublicAndResponsesDoNotExposePasswordHashes() throws Exception {
        AuthDtos.TokenResponse response = new AuthDtos.TokenResponse(
                "access-value",
                "refresh-value",
                "Bearer",
                900,
                new UserDtos.Response(20L, "patient@example.com", UserRole.PATIENT, true, null, null));
        when(authenticationService.login(org.mockito.ArgumentMatchers.any(AuthDtos.LoginRequest.class)))
                .thenReturn(response);
        when(authenticationService.registerPatient(
                org.mockito.ArgumentMatchers.any(AuthDtos.PatientRegistrationRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"patient@example.com","password":"correct-horse-battery-staple"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
        mockMvc.perform(post("/api/auth/register/patient")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"patient@example.com","password":"correct-horse-battery-staple",
                                 "profile":{"fullName":"Patient Name","phone":"555-0101"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    private User user(UserRole role) {
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getEmail()).thenReturn(role.name().toLowerCase() + "@example.com");
        when(user.getRole()).thenReturn(role);
        when(user.isActive()).thenReturn(true);
        return user;
    }

    private String token(UserRole role) {
        long userId = role == UserRole.ADMIN ? 13L : 12L;
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mediconnect")
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim("email", role.name().toLowerCase() + "@example.com")
                .claim("role", role.name())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    @RestController
    static class ProbeController {

        @GetMapping("/api/admin/probe")
        String adminProbe() {
            return "ok";
        }

        @PostMapping("/api/auth/probe")
        String authProbe() {
            return "ok";
        }
    }
}
