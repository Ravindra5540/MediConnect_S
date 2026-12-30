package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.DoctorInstructionDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.DoctorInstruction;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorInstructionRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DoctorInstructionServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-04T03:30:00Z"), ZoneId.of("Asia/Kolkata"));

    @Mock
    private DoctorInstructionRepository instructionRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private UserRepository userRepository;

    @AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void refusesSecondInstructionForAnAppointment() {
        DoctorInstructionService service = new DoctorInstructionService(
                instructionRepository, appointmentRepository, userRepository, CLOCK, new CurrentUserService());
        Appointment appointment = new Appointment();
        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setStartAt(LocalDateTime.now(CLOCK).plusDays(1));
        appointment.setDoctor(doctorForUser(4L));
        when(appointmentRepository.findById(3L)).thenReturn(Optional.of(appointment));
        when(userRepository.findById(4L)).thenReturn(Optional.of(org.mockito.Mockito.mock(User.class)));
        when(instructionRepository.existsByAppointment_Id(3L)).thenReturn(true);
        authenticate(4L);

        assertThrows(ConflictException.class, () -> service.create(
                3L, new DoctorInstructionDtos.Request("Drink warm water.")));
        verify(instructionRepository, never()).save(any(DoctorInstruction.class));
    }

    @Test
    void refusesInstructionsForAnAppointmentAssignedToAnotherDoctor() {
        DoctorInstructionService service = new DoctorInstructionService(
                instructionRepository, appointmentRepository, userRepository, CLOCK, new CurrentUserService());
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctorForUser(20L));
        when(appointmentRepository.findById(3L)).thenReturn(Optional.of(appointment));
        authenticate(4L);

        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.create(
                3L, new DoctorInstructionDtos.Request("Drink warm water.")));
        verify(userRepository, never()).findById(any());
    }

    @Test
    void patientCanReadOnlyInstructionsForTheirOwnAppointment() {
        DoctorInstructionService service = new DoctorInstructionService(
                instructionRepository, appointmentRepository, userRepository, CLOCK, new CurrentUserService());
        User patientUser = org.mockito.Mockito.mock(User.class);
        when(patientUser.getId()).thenReturn(30L);
        PatientProfile patient = new PatientProfile();
        patient.setUser(patientUser);
        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        when(appointmentRepository.findWithParticipantsById(3L)).thenReturn(Optional.of(appointment));
        DoctorInstruction instruction = new DoctorInstruction();
        instruction.setInstructionText("Bring previous reports.");
        when(instructionRepository.findByAppointment_Id(3L)).thenReturn(Optional.of(instruction));
        authenticatePatient(30L);

        PatientDtos.InstructionResponse response = service.getForCurrentPatient(3L);

        org.junit.jupiter.api.Assertions.assertEquals("Bring previous reports.", response.instructionText());
    }

    @Test
    void patientCannotReadAnotherPatientsInstructions() {
        DoctorInstructionService service = new DoctorInstructionService(
                instructionRepository, appointmentRepository, userRepository, CLOCK, new CurrentUserService());
        User owner = org.mockito.Mockito.mock(User.class);
        when(owner.getId()).thenReturn(31L);
        PatientProfile patient = new PatientProfile();
        patient.setUser(owner);
        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        when(appointmentRepository.findWithParticipantsById(3L)).thenReturn(Optional.of(appointment));
        authenticatePatient(30L);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.getForCurrentPatient(3L));
        verify(instructionRepository, never()).findByAppointment_Id(3L);
    }

    private static DoctorProfile doctorForUser(Long id) {
        DoctorProfile doctor = new DoctorProfile();
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getId()).thenReturn(id);
        doctor.setUser(user);
        return doctor;
    }

    private static void authenticate(Long userId) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, "doctor@example.com", UserRole.DOCTOR),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_DOCTOR")));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }

    private static void authenticatePatient(Long userId) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new AuthenticatedUser(userId, "patient@example.com", UserRole.PATIENT),
                null,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_PATIENT")));
        org.springframework.security.core.context.SecurityContextHolder.getContext()
                .setAuthentication(authentication);
    }
}
