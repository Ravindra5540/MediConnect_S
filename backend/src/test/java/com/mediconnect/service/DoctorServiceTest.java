package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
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
    void doctorUpdateContractDoesNotAllowSpecialistReassignment() {
        assertFalse(java.util.Arrays.stream(
                        com.mediconnect.dto.DoctorDtos.UpdateProfileRequest.class.getRecordComponents())
                .anyMatch(component -> component.getName().equals("specialistId")));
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
