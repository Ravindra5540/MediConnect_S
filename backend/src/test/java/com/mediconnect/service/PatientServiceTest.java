package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.UserRepository;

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

    @Test
    void createsProfileOnlyForActivePatientWithoutAnotherProfile() {
        PatientService service = new PatientService(patientRepository, doctorRepository, userRepository);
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
        PatientService service = new PatientService(patientRepository, doctorRepository, userRepository);
        User doctor = org.mockito.Mockito.mock(User.class);
        when(doctor.getRole()).thenReturn(UserRole.DOCTOR);
        when(userRepository.findById(9L)).thenReturn(Optional.of(doctor));
        assertThrows(BusinessRuleException.class, () -> service.createProfile(
                9L, new PatientDtos.ProfileRequest("Name", "123", null, null, null)));

        User patient = org.mockito.Mockito.mock(User.class);
        when(patient.getRole()).thenReturn(UserRole.PATIENT);
        when(patient.isActive()).thenReturn(true);
        when(userRepository.findById(10L)).thenReturn(Optional.of(patient));
        when(patientRepository.findByUser_Id(10L)).thenReturn(Optional.of(new PatientProfile()));
        assertThrows(ConflictException.class, () -> service.createProfile(
                10L, new PatientDtos.ProfileRequest("Name", "123", null, null, null)));
    }
}
