package com.mediconnect.service;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class PatientService {

    private final PatientProfileRepository patientProfileRepository;
    private final DoctorProfileRepository doctorProfileRepository;
    private final UserRepository userRepository;

    public PatientService(
            PatientProfileRepository patientProfileRepository,
            DoctorProfileRepository doctorProfileRepository,
            UserRepository userRepository) {
        this.patientProfileRepository = patientProfileRepository;
        this.doctorProfileRepository = doctorProfileRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public PatientDtos.ProfileResponse createProfile(
            @NotNull Long userId, @Valid PatientDtos.ProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (user.getRole() != UserRole.PATIENT) {
            throw new BusinessRuleException("Only PATIENT users can have patient profiles.");
        }
        if (!user.isActive()) {
            throw new BusinessRuleException("An inactive user cannot receive a patient profile.");
        }
        if (patientProfileRepository.findByUser_Id(userId).isPresent()) {
            throw new ConflictException("The user already has a patient profile.");
        }
        if (doctorProfileRepository.findByUser_Id(userId).isPresent()) {
            throw new ConflictException("A user with a doctor profile cannot receive a patient profile.");
        }

        PatientProfile profile = new PatientProfile();
        profile.setUser(user);
        apply(profile, request);
        return toResponse(patientProfileRepository.save(profile));
    }

    public PatientDtos.ProfileResponse getById(@NotNull Long profileId) {
        return patientProfileRepository.findById(profileId)
                .map(PatientService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile", profileId));
    }

    public PatientDtos.ProfileResponse getByUserId(@NotNull Long userId) {
        return patientProfileRepository.findByUser_Id(userId)
                .map(PatientService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", userId));
    }

    @Transactional
    public PatientDtos.ProfileResponse update(
            @NotNull Long profileId, @Valid PatientDtos.ProfileRequest request) {
        PatientProfile profile = patientProfileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile", profileId));
        apply(profile, request);
        return toResponse(patientProfileRepository.save(profile));
    }

    private static void apply(PatientProfile profile, PatientDtos.ProfileRequest request) {
        profile.setFullName(request.fullName().trim());
        profile.setPhone(request.phone().trim());
        profile.setGender(request.gender() == null ? null : request.gender().trim());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setAddress(request.address() == null ? null : request.address().trim());
    }

    private static PatientDtos.ProfileResponse toResponse(PatientProfile profile) {
        return new PatientDtos.ProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getFullName(),
                profile.getPhone(),
                profile.getGender(),
                profile.getDateOfBirth(),
                profile.getAddress(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }
}
