package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PatientServiceTest {

    @Mock
    private PatientProfileRepository patientRepository;
    @Mock
    private DoctorProfileRepository doctorRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SpecialistRepository specialistRepository;
    @Mock
    private DoctorService doctorService;
    @Mock
    private DoctorAvailabilityService doctorAvailabilityService;

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void createsProfileOnlyForActivePatientWithoutAnotherProfile() {
        PatientService service = service();
        authenticate(4L, UserRole.PATIENT);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getRole()).thenReturn(UserRole.PATIENT);
        when(user.isActive()).thenReturn(true);
        when(userRepository.findById(4L)).thenReturn(Optional.of(user));
        when(patientRepository.findByUser_Id(4L)).thenReturn(Optional.empty());
        when(doctorRepository.findByUser_Id(4L)).thenReturn(Optional.empty());
        when(patientRepository.save(any(PatientProfile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PatientDtos.ProfileResponse response = service.createProfile(
                4L, new PatientDtos.ProfileRequest("Patient Name", "123", null, null, null));

        assertEquals("Patient Name", response.fullName());
        verify(patientRepository).save(any(PatientProfile.class));
    }

    @Test
    void rejectsDoctorRoleAndDuplicateProfile() {
        PatientService service = service();
        authenticate(9L, UserRole.DOCTOR);
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.createProfile(
                9L, new PatientDtos.ProfileRequest("Name", "123", null, null, null)));

        authenticate(10L, UserRole.PATIENT);
        User patient = org.mockito.Mockito.mock(User.class);
        when(patient.getRole()).thenReturn(UserRole.PATIENT);
        when(patient.isActive()).thenReturn(true);
        when(userRepository.findById(10L)).thenReturn(Optional.of(patient));
        when(patientRepository.findByUser_Id(10L)).thenReturn(Optional.of(new PatientProfile()));
        assertThrows(ConflictException.class, () -> service.createProfile(
                10L, new PatientDtos.ProfileRequest("Name", "123", null, null, null)));
    }

    @Test
    void blocksAccessToAnotherPatientsProfileButAllowsAdminAccess() {
        PatientService service = service();
        PatientProfile profile = new PatientProfile();
        User owner = org.mockito.Mockito.mock(User.class);
        when(owner.getId()).thenReturn(10L);
        profile.setUser(owner);
        when(patientRepository.findById(15L)).thenReturn(Optional.of(profile));

        authenticate(11L, UserRole.PATIENT);
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getById(15L));

        authenticate(99L, UserRole.ADMIN);
        assertEquals(10L, service.getById(15L).userId());
    }

    @Test
    void currentPatientCanViewAndUpdateOnlyTheirOwnProfile() {
        PatientService service = service();
        authenticate(10L, UserRole.PATIENT);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(10L);
        when(user.getEmail()).thenReturn("patient@example.test");
        PatientProfile profile = new PatientProfile();
        profile.setUser(user);
        profile.setFullName("Before");
        profile.setPhone("555-0101");
        when(patientRepository.findByUser_Id(10L)).thenReturn(Optional.of(profile));
        when(patientRepository.save(profile)).thenReturn(profile);

        assertEquals("patient@example.test", service.getCurrentProfile().email());
        PatientDtos.ProfileResponse updated = service.updateCurrentProfile(
                new PatientDtos.ProfileRequest("After", "555-0102", "Other", null, "New address"));

        assertEquals("After", updated.fullName());
        assertEquals("Other", profile.getGender());
        verify(patientRepository).save(profile);
    }

    @Test
    void doctorCannotUsePatientDiscoveryOperations() {
        PatientService service = service();
        authenticate(20L, UserRole.DOCTOR);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getAvailableSpecialists(org.springframework.data.domain.Pageable.unpaged()));
    }

    private PatientService service() {
        return new PatientService(
                patientRepository, doctorRepository, specialistRepository,
                doctorService, doctorAvailabilityService, userRepository, new CurrentUserService());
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
