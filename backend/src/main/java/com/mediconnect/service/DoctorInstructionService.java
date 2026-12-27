package com.mediconnect.service;

import java.time.Clock;
import java.time.LocalDateTime;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.DoctorInstructionDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorInstruction;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorInstructionRepository;
import com.mediconnect.repository.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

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

    public DoctorInstructionService(
            DoctorInstructionRepository instructionRepository,
            AppointmentRepository appointmentRepository,
            UserRepository userRepository,
            Clock clock) {
        this.instructionRepository = instructionRepository;
        this.appointmentRepository = appointmentRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public DoctorInstructionDtos.Response create(
            @NotNull Long appointmentId,
            @NotNull Long actingUserId,
            @Valid DoctorInstructionDtos.Request request) {
        Appointment appointment = requireAppointment(appointmentId);
        User creator = requireUser(actingUserId);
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
            @NotNull Long actingUserId,
            @Valid DoctorInstructionDtos.Request request) {
        requireUser(actingUserId);
        Appointment appointment = requireAppointment(appointmentId);
        ensureAppointmentCanReceiveInstructions(appointment);
        DoctorInstruction instruction = instructionRepository.findByAppointment_Id(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor instruction", appointmentId));
        instruction.setInstructionText(request.instructionText().trim());
        return toResponse(instructionRepository.save(instruction));
    }

    public DoctorInstructionDtos.Response getByAppointmentId(@NotNull Long appointmentId) {
        return instructionRepository.findByAppointment_Id(appointmentId)
                .map(DoctorInstructionService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor instruction", appointmentId));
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
