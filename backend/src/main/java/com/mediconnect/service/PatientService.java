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
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class PatientService {

    private final PatientProfileRepository patientProfileRepository;
    private final DoctorProfileRepository doctorProfileRepository;
    private final SpecialistRepository specialistRepository;
    private final DoctorService doctorService;
    private final DoctorAvailabilityService doctorAvailabilityService;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;

    public PatientService(
            PatientProfileRepository patientProfileRepository,
            DoctorProfileRepository doctorProfileRepository,
            SpecialistRepository specialistRepository,
            DoctorService doctorService,
            DoctorAvailabilityService doctorAvailabilityService,
            UserRepository userRepository,
            CurrentUserService currentUserService) {
        this.patientProfileRepository = patientProfileRepository;
        this.doctorProfileRepository = doctorProfileRepository;
        this.specialistRepository = specialistRepository;
        this.doctorService = doctorService;
        this.doctorAvailabilityService = doctorAvailabilityService;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public PatientDtos.ProfileResponse createProfile(
            @NotNull Long userId, @Valid PatientDtos.ProfileRequest request) {
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, userId);
        return createProfileForUser(userId, request);
    }

    @Transactional
    public PatientDtos.ProfileResponse createProfileForRegistration(
            @NotNull User user, @Valid PatientDtos.ProfileRequest request) {
        if (user.getId() == null || user.getRole() != UserRole.PATIENT || !user.isActive()) {
            throw new BusinessRuleException("An active, persisted PATIENT user is required for registration.");
        }
        return createProfileForUser(user.getId(), request);
    }

    private PatientDtos.ProfileResponse createProfileForUser(
            Long userId, PatientDtos.ProfileRequest request) {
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
        PatientProfile profile = patientProfileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile", profileId));
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, profile.getUser().getId());
        return toResponse(profile);
    }

    public PatientDtos.ProfileResponse getByUserId(@NotNull Long userId) {
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, userId);
        return patientProfileRepository.findByUser_Id(userId)
                .map(PatientService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", userId));
    }

    public PatientDtos.ProfileResponse getCurrentProfile() {
        Long userId = requireCurrentPatientId();
        return patientProfileRepository.findByUser_Id(userId)
                .map(PatientService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", userId));
    }

    @Transactional
    public PatientDtos.ProfileResponse update(
            @NotNull Long profileId, @Valid PatientDtos.ProfileRequest request) {
        PatientProfile profile = patientProfileRepository.findById(profileId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile", profileId));
        currentUserService.requireRoleOwnerOrAdmin(UserRole.PATIENT, profile.getUser().getId());
        apply(profile, request);
        return toResponse(patientProfileRepository.save(profile));
    }

    @Transactional
    public PatientDtos.ProfileResponse updateCurrentProfile(
            @Valid PatientDtos.ProfileRequest request) {
        Long userId = requireCurrentPatientId();
        PatientProfile profile = patientProfileRepository.findByUser_Id(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile for user", userId));
        apply(profile, request);
        return toResponse(patientProfileRepository.save(profile));
    }

    public Page<PatientDtos.SpecialistSummary> getAvailableSpecialists(@NotNull Pageable pageable) {
        requireCurrentPatientId();
        return specialistRepository.findByActiveTrue(pageable)
                .map(specialist -> new PatientDtos.SpecialistSummary(
                        specialist.getId(),
                        specialist.getName(),
                        specialist.getDescription(),
                        doctorProfileRepository
                                .countBySpecialist_IdAndSpecialist_ActiveTrueAndUser_ActiveTrueAndAcceptingAppointmentsTrue(
                                        specialist.getId())));
    }

    public Page<PatientDtos.DoctorDiscoveryResponse> getAvailableDoctors(
            @NotNull Long specialistId, @NotNull Pageable pageable) {
        requireCurrentPatientId();
        return doctorService.getBySpecialist(specialistId, pageable)
                .map(doctor -> new PatientDtos.DoctorDiscoveryResponse(
                        doctor,
                        doctorAvailabilityService.getPatientWeeklyAvailability(doctor.id())));
    }

    private static void apply(PatientProfile profile, PatientDtos.ProfileRequest request) {
        profile.setFullName(request.fullName().trim());
        profile.setPhone(request.phone().trim());
        profile.setGender(request.gender() == null ? null : request.gender().trim());
        profile.setDateOfBirth(request.dateOfBirth());
        profile.setAddress(request.address() == null ? null : request.address().trim());
    }

    static PatientDtos.ProfileResponse toResponse(PatientProfile profile) {
        return new PatientDtos.ProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getUser().getEmail(),
                profile.getFullName(),
                profile.getPhone(),
                profile.getGender(),
                profile.getDateOfBirth(),
                profile.getAddress(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }

    private Long requireCurrentPatientId() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new AccessDeniedException("This operation is restricted to patients.");
        }
        return currentUser.userId();
    }
}
