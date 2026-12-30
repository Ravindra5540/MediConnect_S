package com.mediconnect.service;

import java.math.BigDecimal;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.Specialist;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class DoctorService {

    private final DoctorProfileRepository doctorProfileRepository;
    private final PatientProfileRepository patientProfileRepository;
    private final UserRepository userRepository;
    private final SpecialistRepository specialistRepository;
    private final CurrentUserService currentUserService;

    public DoctorService(
            DoctorProfileRepository doctorProfileRepository,
            PatientProfileRepository patientProfileRepository,
            UserRepository userRepository,
            SpecialistRepository specialistRepository,
            CurrentUserService currentUserService) {
        this.doctorProfileRepository = doctorProfileRepository;
        this.patientProfileRepository = patientProfileRepository;
        this.userRepository = userRepository;
        this.specialistRepository = specialistRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public DoctorDtos.ProfileResponse createProfile(
            @NotNull Long userId, @Valid DoctorDtos.CreateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (user.getRole() != UserRole.DOCTOR) {
            throw new BusinessRuleException("Only DOCTOR users can have doctor profiles.");
        }
        if (!user.isActive()) {
            throw new BusinessRuleException("An inactive user cannot receive a doctor profile.");
        }
        if (doctorProfileRepository.findByUser_Id(userId).isPresent()) {
            throw new ConflictException("The user already has a doctor profile.");
        }
        if (patientProfileRepository.findByUser_Id(userId).isPresent()) {
            throw new ConflictException("A user with a patient profile cannot receive a doctor profile.");
        }

        Specialist specialist = requireActiveSpecialist(request.specialistId());
        DoctorProfile profile = new DoctorProfile();
        profile.setUser(user);
        profile.setSpecialist(specialist);
        apply(profile, request.fullName(), request.phone(), request.qualification(),
                request.experienceYears(), request.consultationFee(), request.bio(), request.profileImageUrl());
        return toResponse(doctorProfileRepository.save(profile));
    }

    public DoctorDtos.ProfileResponse getById(@NotNull Long profileId) {
        return doctorProfileRepository.findById(profileId)
                .map(DoctorService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", profileId));
    }

    public DoctorDtos.ProfileResponse getByUserId(@NotNull Long userId) {
        return doctorProfileRepository.findByUser_Id(userId)
                .map(DoctorService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile for user", userId));
    }

    public DoctorDtos.ProfileResponse getCurrentProfile() {
        return toResponse(requireCurrentDoctorProfile());
    }

    public Page<DoctorDtos.ProfileResponse> getBySpecialist(
            @NotNull Long specialistId, @NotNull Pageable pageable) {
        requireSpecialist(specialistId);
        return doctorProfileRepository
                .findBySpecialist_IdAndSpecialist_ActiveTrueAndUser_ActiveTrueAndAcceptingAppointmentsTrue(
                        specialistId, pageable)
                .map(DoctorService::toResponse);
    }

    public Page<DoctorDtos.ProfileResponse> getActiveDoctors(@NotNull Pageable pageable) {
        return doctorProfileRepository
                .findByUser_ActiveTrueAndSpecialist_ActiveTrueAndAcceptingAppointmentsTrue(pageable)
                .map(DoctorService::toResponse);
    }

    public Page<DoctorDtos.ProfileResponse> searchByName(String name, @NotNull Pageable pageable) {
        if (name == null || name.isBlank()) {
            return Page.empty(pageable);
        }
        return doctorProfileRepository
                .findByFullNameContainingIgnoreCaseAndUser_ActiveTrue(name.trim(), pageable)
                .map(DoctorService::toResponse);
    }

    @Transactional
    public DoctorDtos.ProfileResponse update(
            @NotNull Long profileId, @Valid DoctorDtos.UpdateProfileRequest request) {
        DoctorProfile profile = doctorProfileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", profileId));
        if (request.specialistId() != null) {
            profile.setSpecialist(requireActiveSpecialist(request.specialistId()));
        }
        apply(profile, request.fullName(), request.phone(), request.qualification(),
                request.experienceYears(), request.consultationFee(), request.bio(), request.profileImageUrl());
        return toResponse(doctorProfileRepository.save(profile));
    }

    @Transactional
    public DoctorDtos.ProfileResponse updateCurrentProfile(
            @Valid DoctorDtos.SelfUpdateProfileRequest request) {
        DoctorProfile profile = requireCurrentDoctorProfile();
        apply(profile, request.fullName(), request.phone(), request.qualification(),
                request.experienceYears(), request.consultationFee(), request.bio(), request.profileImageUrl());
        return toResponse(doctorProfileRepository.save(profile));
    }

    @Transactional
    public DoctorDtos.ProfileResponse setAcceptingAppointments(@NotNull Long profileId, boolean accepting) {
        DoctorProfile profile = doctorProfileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", profileId));
        profile.setAcceptingAppointments(accepting);
        return toResponse(doctorProfileRepository.save(profile));
    }

    private Specialist requireActiveSpecialist(Long specialistId) {
        if (specialistId == null) {
            throw new BusinessRuleException("A specialist is required for a doctor profile.");
        }
        Specialist specialist = specialistRepository.findByIdForUpdate(specialistId)
                .orElseThrow(() -> new ResourceNotFoundException("Specialist", specialistId));
        if (!specialist.isActive()) {
            throw new BusinessRuleException("An inactive specialist cannot be assigned to a doctor.");
        }
        return specialist;
    }

    private Specialist requireSpecialist(Long specialistId) {
        if (specialistId == null) {
            throw new BusinessRuleException("A specialist is required for a doctor profile.");
        }
        return specialistRepository.findById(specialistId)
                .orElseThrow(() -> new ResourceNotFoundException("Specialist", specialistId));
    }

    private DoctorProfile requireCurrentDoctorProfile() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.DOCTOR) {
            throw new AccessDeniedException("Doctor profile access is restricted to doctors.");
        }
        return doctorProfileRepository.findByUser_Id(currentUser.userId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Doctor profile for user", currentUser.userId()));
    }

    private static void apply(
            DoctorProfile profile,
            String fullName,
            String phone,
            String qualification,
            Integer experienceYears,
            BigDecimal consultationFee,
            String bio,
            String profileImageUrl) {
        if (experienceYears == null || experienceYears < 0 || experienceYears > 65535) {
            throw new BusinessRuleException("Experience years must be between 0 and 65535.");
        }
        if (consultationFee != null && consultationFee.signum() < 0) {
            throw new BusinessRuleException("Consultation fee cannot be negative.");
        }
        if (consultationFee != null
                && (consultationFee.scale() > 2
                        || consultationFee.precision() - consultationFee.scale() > 8)) {
            throw new BusinessRuleException("Consultation fee must fit DECIMAL(10, 2).");
        }
        profile.setFullName(fullName.trim());
        profile.setPhone(phone.trim());
        profile.setQualification(qualification.trim());
        profile.setExperienceYears(experienceYears);
        profile.setConsultationFee(consultationFee);
        profile.setBio(bio);
        profile.setProfileImageUrl(profileImageUrl == null ? null : profileImageUrl.trim());
    }

    static DoctorDtos.ProfileResponse toResponse(DoctorProfile profile) {
        return new DoctorDtos.ProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getSpecialist().getId(),
                profile.getSpecialist().getName(),
                profile.getFullName(),
                profile.getPhone(),
                profile.getQualification(),
                profile.getExperienceYears(),
                profile.getConsultationFee(),
                profile.getBio(),
                profile.getProfileImageUrl(),
                profile.isAcceptingAppointments(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }
}
