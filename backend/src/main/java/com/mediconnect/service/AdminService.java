package com.mediconnect.service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.DatabaseConstraintViolation;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.AdminDtos;
import com.mediconnect.dto.DoctorDtos;
import com.mediconnect.dto.PatientDtos;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.PatientProfileRepository;
import com.mediconnect.repository.SpecialistRepository;
import com.mediconnect.repository.UserRepository;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class AdminService {

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final DoctorProfileRepository doctorProfileRepository;
    private final PatientProfileRepository patientProfileRepository;
    private final SpecialistRepository specialistRepository;
    private final AppointmentRepository appointmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final DoctorService doctorService;
    private final PatientService patientService;
    private final UserService userService;
    private final SpecialistService specialistService;

    public AdminService(
            CurrentUserService currentUserService,
            UserRepository userRepository,
            DoctorProfileRepository doctorProfileRepository,
            PatientProfileRepository patientProfileRepository,
            SpecialistRepository specialistRepository,
            AppointmentRepository appointmentRepository,
            PasswordEncoder passwordEncoder,
            DoctorService doctorService,
            PatientService patientService,
            UserService userService,
            SpecialistService specialistService) {
        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.doctorProfileRepository = doctorProfileRepository;
        this.patientProfileRepository = patientProfileRepository;
        this.specialistRepository = specialistRepository;
        this.appointmentRepository = appointmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.doctorService = doctorService;
        this.patientService = patientService;
        this.userService = userService;
        this.specialistService = specialistService;
    }

    public AdminDtos.DashboardResponse getDashboard() {
        currentUserService.requireAdmin();
        List<AdminDtos.AppointmentStatusCount> statusCounts = Arrays.stream(AppointmentStatus.values())
                .map(status -> new AdminDtos.AppointmentStatusCount(
                        status, appointmentRepository.countByStatus(status)))
                .toList();
        return new AdminDtos.DashboardResponse(
                doctorProfileRepository.count(),
                patientProfileRepository.count(),
                specialistRepository.count(),
                appointmentRepository.count(),
                statusCounts,
                appointmentRepository.findTop5ByOrderByCreatedAtDescIdDesc().stream()
                        .map(AdminService::toRecentAppointmentResponse)
                        .toList());
    }

    @Transactional
    public AdminDtos.DoctorResponse createDoctor(@Valid AdminDtos.CreateDoctorRequest request) {
        currentUserService.requireAdmin();
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("A user with this email already exists.");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessRuleException("Password exceeds the supported length.");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.DOCTOR);
        user.setActive(true);
        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            if (DatabaseConstraintViolation.isViolationOf(exception, "uq_users_email")) {
                throw new ConflictException("A user with this email already exists.");
            }
            throw exception;
        }

        DoctorDtos.ProfileResponse profile = doctorService.createProfile(user.getId(), request.profile());
        return new AdminDtos.DoctorResponse(UserService.toResponse(user), profile);
    }

    public Page<AdminDtos.DoctorResponse> getDoctors(@NotNull Pageable pageable) {
        return getDoctors(null, null, pageable);
    }

    public Page<AdminDtos.DoctorResponse> getDoctors(
            String name, Long specialistId, @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        validateOptionalId(specialistId, "specialist");
        return doctorProfileRepository.searchForAdmin(normalizeSearch(name), specialistId, pageable)
                .map(profile -> new AdminDtos.DoctorResponse(
                        UserService.toResponse(profile.getUser()),
                        DoctorService.toResponse(profile)));
    }

    public Page<AdminDtos.DoctorResponse> getDoctorsBySpecialist(
            @NotNull Long specialistId, @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        validateRequiredId(specialistId, "specialist");
        specialistService.getById(specialistId);
        return doctorProfileRepository.searchForAdmin(null, specialistId, pageable)
                .map(profile -> new AdminDtos.DoctorResponse(
                        UserService.toResponse(profile.getUser()),
                        DoctorService.toResponse(profile)));
    }

    public AdminDtos.DoctorResponse getDoctor(@NotNull Long doctorProfileId) {
        currentUserService.requireAdmin();
        DoctorProfile profile = doctorProfileRepository.findWithAccountAndSpecialistById(doctorProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", doctorProfileId));
        return new AdminDtos.DoctorResponse(
                UserService.toResponse(profile.getUser()),
                DoctorService.toResponse(profile));
    }

    @Transactional
    public AdminDtos.DoctorResponse updateDoctor(
            @NotNull Long doctorProfileId, @Valid AdminDtos.UpdateDoctorRequest request) {
        currentUserService.requireAdmin();
        DoctorProfile profile = requireDoctor(doctorProfileId);
        UserDtos.Response account = userService.update(
                profile.getUser().getId(), request.account());
        DoctorDtos.ProfileResponse updatedProfile = doctorService.update(
                doctorProfileId, request.profile());
        return new AdminDtos.DoctorResponse(account, updatedProfile);
    }

    @Transactional
    public AdminDtos.DoctorResponse setDoctorActive(
            @NotNull Long doctorProfileId, @Valid AdminDtos.AccountStatusRequest request) {
        currentUserService.requireAdmin();
        DoctorProfile profile = requireDoctor(doctorProfileId);
        UserDtos.Response account = request.active()
                ? userService.activate(profile.getUser().getId())
                : userService.deactivate(profile.getUser().getId());
        return new AdminDtos.DoctorResponse(
                account,
                DoctorService.toResponse(profile));
    }

    public Page<AdminDtos.PatientResponse> getPatients(@NotNull Pageable pageable) {
        return getPatients(null, null, pageable);
    }

    public Page<AdminDtos.PatientResponse> getPatients(
            String name, String email, @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        return patientProfileRepository.searchForAdmin(
                        normalizeSearch(name), normalizeEmailSearch(email), pageable)
                .map(profile -> new AdminDtos.PatientResponse(
                        UserService.toResponse(profile.getUser()),
                        PatientService.toResponse(profile)));
    }

    public AdminDtos.PatientResponse getPatient(@NotNull Long patientProfileId) {
        currentUserService.requireAdmin();
        PatientProfile profile = requirePatient(patientProfileId);
        return new AdminDtos.PatientResponse(
                UserService.toResponse(profile.getUser()),
                PatientService.toResponse(profile));
    }

    @Transactional
    public AdminDtos.PatientResponse updatePatient(
            @NotNull Long patientProfileId, @Valid AdminDtos.UpdatePatientRequest request) {
        currentUserService.requireAdmin();
        PatientProfile profile = requirePatient(patientProfileId);
        UserDtos.Response account = userService.update(
                profile.getUser().getId(), request.account());
        PatientDtos.ProfileResponse updatedProfile = patientService.update(
                patientProfileId, request.profile());
        return new AdminDtos.PatientResponse(account, updatedProfile);
    }

    @Transactional
    public AdminDtos.PatientResponse setPatientActive(
            @NotNull Long patientProfileId, @Valid AdminDtos.AccountStatusRequest request) {
        currentUserService.requireAdmin();
        PatientProfile profile = requirePatient(patientProfileId);
        UserDtos.Response account = request.active()
                ? userService.activate(profile.getUser().getId())
                : userService.deactivate(profile.getUser().getId());
        return new AdminDtos.PatientResponse(account, PatientService.toResponse(profile));
    }

    public Page<SpecialistDtos.Response> getSpecialists(@NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        return specialistService.getAll(pageable);
    }

    public SpecialistDtos.Response getSpecialist(@NotNull Long specialistId) {
        currentUserService.requireAdmin();
        return specialistService.getById(specialistId);
    }

    @Transactional
    public SpecialistDtos.Response createSpecialist(@Valid SpecialistDtos.Request request) {
        currentUserService.requireAdmin();
        return specialistService.create(request);
    }

    @Transactional
    public SpecialistDtos.Response updateSpecialist(
            @NotNull Long specialistId, @Valid SpecialistDtos.Request request) {
        currentUserService.requireAdmin();
        return specialistService.update(specialistId, request);
    }

    @Transactional
    public SpecialistDtos.Response setSpecialistActive(
            @NotNull Long specialistId, @Valid AdminDtos.AccountStatusRequest request) {
        currentUserService.requireAdmin();
        validateRequiredId(specialistId, "specialist");
        return request.active()
                ? specialistService.activate(specialistId)
                : specialistService.deactivate(specialistId);
    }

    @Transactional
    public void deleteSpecialist(@NotNull Long specialistId) {
        currentUserService.requireAdmin();
        specialistService.delete(specialistId);
    }

    public Page<AdminDtos.AppointmentResponse> getAppointments(
            AppointmentStatus status, LocalDateTime from, LocalDateTime to, @NotNull Pageable pageable) {
        return getAppointments(status, from, to, null, null, pageable);
    }

    public Page<AdminDtos.AppointmentResponse> getAppointments(
            AppointmentStatus status,
            LocalDateTime from,
            LocalDateTime to,
            Long doctorId,
            Long patientId,
            @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessRuleException("The appointment start time range is invalid.");
        }
        validateOptionalId(doctorId, "doctor");
        validateOptionalId(patientId, "patient");
        return appointmentRepository.findForAdmin(status, from, to, doctorId, patientId, pageable)
                .map(AdminService::toAppointmentResponse);
    }

    public Page<AdminDtos.AppointmentResponse> getPatientAppointments(
            @NotNull Long patientProfileId, @NotNull Pageable pageable) {
        currentUserService.requireAdmin();
        requirePatient(patientProfileId);
        return appointmentRepository.findByPatient_IdOrderByStartAtDesc(patientProfileId, pageable)
                .map(AdminService::toAppointmentResponse);
    }

    public AdminDtos.AppointmentResponse getAppointment(@NotNull Long appointmentId) {
        currentUserService.requireAdmin();
        Appointment appointment = appointmentRepository.findWithParticipantsById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", appointmentId));
        return toAppointmentResponse(appointment);
    }

    private DoctorProfile requireDoctor(Long doctorProfileId) {
        return doctorProfileRepository.findWithAccountAndSpecialistById(doctorProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", doctorProfileId));
    }

    private PatientProfile requirePatient(Long patientProfileId) {
        return patientProfileRepository.findWithAccountById(patientProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient profile", patientProfileId));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeSearch(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String normalizeEmailSearch(String value) {
        return value == null || value.isBlank() ? null : normalizeEmail(value);
    }

    private static void validateOptionalId(Long id, String resourceName) {
        if (id != null && id <= 0) {
            throw new BusinessRuleException("The " + resourceName + " ID must be positive.");
        }
    }

    private static void validateRequiredId(Long id, String resourceName) {
        if (id == null || id <= 0) {
            throw new BusinessRuleException("The " + resourceName + " ID must be positive.");
        }
    }

    private static AdminDtos.RecentAppointmentResponse toRecentAppointmentResponse(Appointment appointment) {
        return new AdminDtos.RecentAppointmentResponse(
                appointment.getId(),
                appointment.getPatient().getFullName(),
                appointment.getDoctor().getFullName(),
                appointment.getDoctor().getSpecialist().getName(),
                appointment.getStartAt(),
                appointment.getEndAt(),
                appointment.getStatus());
    }

    private static AdminDtos.AppointmentResponse toAppointmentResponse(Appointment appointment) {
        return new AdminDtos.AppointmentResponse(
                AppointmentService.toResponse(appointment),
                new AdminDtos.PatientSummary(
                        appointment.getPatient().getId(),
                        appointment.getPatient().getUser().getId(),
                        appointment.getPatient().getUser().getEmail(),
                        appointment.getPatient().getFullName(),
                        appointment.getPatient().getPhone()),
                new AdminDtos.DoctorSummary(
                        appointment.getDoctor().getId(),
                        appointment.getDoctor().getUser().getId(),
                        appointment.getDoctor().getUser().getEmail(),
                        appointment.getDoctor().getFullName(),
                        appointment.getDoctor().getQualification(),
                        appointment.getDoctor().getSpecialist().getId(),
                        appointment.getDoctor().getSpecialist().getName()));
    }
}
