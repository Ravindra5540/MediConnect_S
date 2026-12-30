package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.Specialist;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DoctorServiceTest {

    @Mock
    private DoctorProfileRepository doctorRepository;
    @Mock
    private PatientProfileRepository patientRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private SpecialistRepository specialistRepository;

    @Test
    void doctorUpdateCanReassignToAnActiveSpecialist() {
        DoctorService service = new DoctorService(
                doctorRepository, patientRepository, userRepository, specialistRepository);
        Specialist specialist = new Specialist();
        ReflectionTestUtils.setField(specialist, "id", 3L);
        specialist.setName("Cardiology");
        DoctorProfile profile = new DoctorProfile();
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(7L);
        profile.setUser(user);
        when(doctorRepository.findById(12L)).thenReturn(Optional.of(profile));
        when(specialistRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(specialist));
        when(doctorRepository.save(profile)).thenReturn(profile);

        DoctorDtos.ProfileResponse response = service.update(12L,
                new DoctorDtos.UpdateProfileRequest(
                        3L, "Doctor Name", "555-0101", "MD", 5, null, null, null));

        assertSame(specialist, profile.getSpecialist());
        assertEquals(3L, response.specialistId());
    }

    @Test
    void rejectsProfileForNonDoctorUser() {
        DoctorService service = new DoctorService(
                doctorRepository, patientRepository, userRepository, specialistRepository);
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getRole()).thenReturn(UserRole.PATIENT);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));

        assertThrows(BusinessRuleException.class, () -> service.createProfile(
                5L, new com.mediconnect.dto.DoctorDtos.CreateProfileRequest(
                        1L, "Doctor", "123", "MBBS", 2, null, null, null)));
    }
}
