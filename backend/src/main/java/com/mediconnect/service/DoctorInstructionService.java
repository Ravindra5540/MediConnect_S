package com.mediconnect.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.DoctorInstructionDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorInstruction;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorInstructionRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class DoctorInstructionService {

    private final DoctorInstructionRepository instructionRepository;
    private final AppointmentRepository appointmentRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final CurrentUserService currentUserService;

    public DoctorInstructionService(
            DoctorInstructionRepository instructionRepository,
            AppointmentRepository appointmentRepository,
            UserRepository userRepository,
            Clock clock,
            CurrentUserService currentUserService) {
        this.instructionRepository = instructionRepository;
        this.appointmentRepository = appointmentRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public DoctorInstructionDtos.Response create(
            @NotNull Long appointmentId,
            @Valid DoctorInstructionDtos.Request request) {
        Appointment appointment = requireAppointment(appointmentId);
        AuthenticatedUser currentUser = requireAssignedDoctor(appointment);
        User creator = requireUser(currentUser.userId());
        ensureAppointmentCanReceiveInstructions(appointment);
        if (instructionRepository.existsByAppointment_Id(appointmentId)) {
            throw new ConflictException("An instruction record already exists for this appointment.");
        }

        DoctorInstruction instruction = new DoctorInstruction();
        instruction.setAppointment(appointment);
        instruction.setCreatedBy(creator);
        instruction.setInstructionText(request.instructionText().trim());
        return toResponse(instructionRepository.save(instruction));
    }

    @Transactional
    public DoctorInstructionDtos.Response update(
            @NotNull Long appointmentId,
            @Valid DoctorInstructionDtos.Request request) {
        Appointment appointment = requireAppointment(appointmentId);
        requireAssignedDoctor(appointment);
        ensureAppointmentCanReceiveInstructions(appointment);
        DoctorInstruction instruction = instructionRepository.findByAppointment_Id(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor instruction", appointmentId));
        instruction.setInstructionText(request.instructionText().trim());
        return toResponse(instructionRepository.save(instruction));
    }

    public DoctorInstructionDtos.Response getByAppointmentId(@NotNull Long appointmentId) {
        Appointment appointment = requireAppointment(appointmentId);
        requireAssignedDoctor(appointment);
        return instructionRepository.findByAppointment_Id(appointmentId)
                .map(DoctorInstructionService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor instruction", appointmentId));
    }

    public PatientDtos.InstructionResponse getForCurrentPatient(@NotNull Long appointmentId) {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new AccessDeniedException("Patient instruction access is restricted to patients.");
        }
        Appointment appointment = appointmentRepository.findWithParticipantsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        if (!Objects.equals(currentUser.userId(), appointment.getPatient().getUser().getId())) {
            throw new AccessDeniedException("The authenticated patient cannot access these instructions.");
        }
        return instructionRepository.findByAppointment_Id(appointmentId)
                .map(instruction -> new PatientDtos.InstructionResponse(
                        instruction.getId(),
                        appointmentId,
                        instruction.getInstructionText(),
                        instruction.getCreatedAt(),
                        instruction.getUpdatedAt()))
                .orElseThrow(() -> new ResourceNotFoundException("Doctor instruction", appointmentId));
    }

    private AuthenticatedUser requireAssignedDoctor(Appointment appointment) {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.DOCTOR
                || !Objects.equals(currentUser.userId(), appointment.getDoctor().getUser().getId())) {
            throw new AccessDeniedException("Only the assigned doctor can access appointment instructions.");
        }
        return currentUser;
    }

    private void ensureAppointmentCanReceiveInstructions(Appointment appointment) {
        if (appointment.getStatus() != AppointmentStatus.PENDING
                && appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new BusinessRuleException("Temporary instructions are available only before a consultation is closed.");
        }
        if (!appointment.getStartAt().isAfter(LocalDateTime.now(clock))) {
            throw new BusinessRuleException("Temporary instructions must be provided before the appointment starts.");
        }
    }

    private Appointment requireAppointment(Long appointmentId) {
        return appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    private static DoctorInstructionDtos.Response toResponse(DoctorInstruction instruction) {
        return new DoctorInstructionDtos.Response(
                instruction.getId(),
                instruction.getAppointment().getId(),
                instruction.getInstructionText(),
                instruction.getCreatedBy().getId(),
                instruction.getCreatedAt(),
                instruction.getUpdatedAt());
    }
}
