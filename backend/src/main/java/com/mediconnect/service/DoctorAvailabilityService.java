package com.mediconnect.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.AvailabilityDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.AvailabilityException;
import com.mediconnect.entity.DoctorAvailability;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.enums.AvailabilityExceptionType;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.AppointmentRepository;
import com.mediconnect.repository.AvailabilityExceptionRepository;
import com.mediconnect.repository.DoctorAvailabilityRepository;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.security.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class DoctorAvailabilityService {

    private static final int DEFAULT_SLOT_DURATION_MINUTES = 30;

    private final DoctorAvailabilityRepository availabilityRepository;
    private final AvailabilityExceptionRepository exceptionRepository;
    private final DoctorProfileRepository doctorProfileRepository;
    private final AppointmentRepository appointmentRepository;
    private final EntityManager entityManager;
    private final Clock clock;
    private final CurrentUserService currentUserService;

    public DoctorAvailabilityService(
            DoctorAvailabilityRepository availabilityRepository,
            AvailabilityExceptionRepository exceptionRepository,
            DoctorProfileRepository doctorProfileRepository,
            AppointmentRepository appointmentRepository,
            EntityManager entityManager,
            Clock clock,
            CurrentUserService currentUserService) {
        this.availabilityRepository = availabilityRepository;
        this.exceptionRepository = exceptionRepository;
        this.doctorProfileRepository = doctorProfileRepository;
        this.appointmentRepository = appointmentRepository;
        this.entityManager = entityManager;
        this.clock = clock;
        this.currentUserService = currentUserService;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ScheduleResponse createWeeklyAvailability(
            @NotNull Long doctorId, @Valid AvailabilityDtos.ScheduleRequest request) {
        requireCurrentDoctor(doctorId);
        int slotDuration = request.slotDurationMinutes() == null
                ? DEFAULT_SLOT_DURATION_MINUTES
                : request.slotDurationMinutes();
        validateSchedule(request.dayOfWeek(), request.startTime(), request.endTime(), slotDuration);

        DoctorProfile doctor = lockDoctor(doctorId);
        List<DoctorAvailability> sameDay = availabilityRepository
                .findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(doctorId, request.dayOfWeek());
        DoctorAvailability inactiveExactMatch = sameDay.stream()
                .filter(schedule -> !schedule.isActive())
                .filter(schedule -> schedule.getStartTime().equals(request.startTime())
                        && schedule.getEndTime().equals(request.endTime()))
                .findFirst()
                .orElse(null);
        ensureNoActiveOverlap(sameDay, null, request.startTime(), request.endTime());

        if (inactiveExactMatch != null) {
            ScheduleInterval previousInterval = new ScheduleInterval(
                    inactiveExactMatch.getDayOfWeek(),
                    inactiveExactMatch.getStartTime(),
                    inactiveExactMatch.getEndTime(),
                    inactiveExactMatch.getSlotDurationMinutes(),
                    true);
            inactiveExactMatch.setSlotDurationMinutes(slotDuration);
            inactiveExactMatch.setActive(true);
            ensureScheduleChangePreservesAppointments(
                    doctorId,
                    previousInterval,
                    availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(doctorId));
            return toScheduleResponse(availabilityRepository.save(inactiveExactMatch));
        }

        DoctorAvailability schedule = new DoctorAvailability();
        schedule.setDoctor(doctor);
        schedule.setDayOfWeek(request.dayOfWeek());
        schedule.setStartTime(request.startTime());
        schedule.setEndTime(request.endTime());
        schedule.setSlotDurationMinutes(slotDuration);
        schedule.setActive(true);
        return toScheduleResponse(availabilityRepository.save(schedule));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ScheduleResponse updateWeeklyAvailability(
            @NotNull Long availabilityId, @Valid AvailabilityDtos.ScheduleRequest request) {
        DoctorAvailability schedule = requireSchedule(availabilityId);
        Long doctorId = schedule.getDoctor().getId();
        requireCurrentDoctor(doctorId);
        lockDoctor(doctorId);
        ScheduleInterval previousInterval = ScheduleInterval.from(schedule);
        int slotDuration = request.slotDurationMinutes() == null
                ? DEFAULT_SLOT_DURATION_MINUTES
                : request.slotDurationMinutes();
        validateSchedule(request.dayOfWeek(), request.startTime(), request.endTime(), slotDuration);

        List<DoctorAvailability> targetDay = availabilityRepository
                .findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(schedule.getDoctor().getId(), request.dayOfWeek());
        boolean duplicateInterval = targetDay.stream()
                .anyMatch(other -> !Objects.equals(other.getId(), schedule.getId())
                        && other.getStartTime().equals(request.startTime())
                        && other.getEndTime().equals(request.endTime()));
        if (duplicateInterval) {
            throw new ConflictException("A schedule with the same doctor, weekday and interval already exists.");
        }
        if (schedule.isActive()) {
            ensureNoActiveOverlap(targetDay, schedule.getId(), request.startTime(), request.endTime());
        }

        schedule.setDayOfWeek(request.dayOfWeek());
        schedule.setStartTime(request.startTime());
        schedule.setEndTime(request.endTime());
        schedule.setSlotDurationMinutes(slotDuration);
        ensureScheduleChangePreservesAppointments(
                doctorId,
                previousInterval,
                availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(doctorId));
        return toScheduleResponse(availabilityRepository.save(schedule));
    }

    public List<AvailabilityDtos.ScheduleResponse> getDoctorAvailability(@NotNull Long doctorId) {
        requireCurrentDoctor(doctorId);
        return availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(doctorId).stream()
                .map(DoctorAvailabilityService::toScheduleResponse)
                .toList();
    }

    public List<AvailabilityDtos.ScheduleResponse> getAvailabilityByWeekday(
            @NotNull Long doctorId, int dayOfWeek) {
        validateWeekday(dayOfWeek);
        requireCurrentDoctor(doctorId);
        return availabilityRepository.findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(doctorId, dayOfWeek)
                .stream()
                .map(DoctorAvailabilityService::toScheduleResponse)
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ScheduleResponse activateAvailability(@NotNull Long availabilityId) {
        DoctorAvailability schedule = requireSchedule(availabilityId);
        requireCurrentDoctor(schedule.getDoctor().getId());
        lockDoctor(schedule.getDoctor().getId());
        if (!schedule.isActive()) {
            List<DoctorAvailability> sameDay = availabilityRepository
                    .findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(
                            schedule.getDoctor().getId(), schedule.getDayOfWeek());
            ensureNoActiveOverlap(sameDay, schedule.getId(), schedule.getStartTime(), schedule.getEndTime());
            schedule.setActive(true);
            availabilityRepository.save(schedule);
        }
        return toScheduleResponse(schedule);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ScheduleResponse deactivateAvailability(@NotNull Long availabilityId) {
        DoctorAvailability schedule = requireSchedule(availabilityId);
        Long doctorId = schedule.getDoctor().getId();
        requireCurrentDoctor(doctorId);
        lockDoctor(doctorId);
        ScheduleInterval previousInterval = ScheduleInterval.from(schedule);
        schedule.setActive(false);
        ensureScheduleChangePreservesAppointments(
                doctorId,
                previousInterval,
                availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(doctorId));
        return toScheduleResponse(availabilityRepository.save(schedule));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ExceptionResponse createUnavailableDate(
            @NotNull Long doctorId, @Valid AvailabilityDtos.UnavailableDateRequest request) {
        requireCurrentDoctor(doctorId);
        DoctorProfile doctor = lockDoctor(doctorId);
        ensureNoExistingException(doctorId, request.exceptionDate());
        LocalDate date = request.exceptionDate();
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDay = date.plusDays(1).atStartOfDay();
        if (appointmentRepository.countOverlappingPendingOrConfirmedAppointments(doctorId, dayStart, nextDay) > 0) {
            throw new ConflictException("An unavailable date cannot invalidate a pending or confirmed appointment.");
        }

        AvailabilityException exception = new AvailabilityException();
        exception.setDoctor(doctor);
        exception.setExceptionDate(date);
        exception.setExceptionType(AvailabilityExceptionType.UNAVAILABLE);
        exception.setReason(normalizeReason(request.reason()));
        return toExceptionResponse(exceptionRepository.save(exception));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AvailabilityDtos.ExceptionResponse createCustomHours(
            @NotNull Long doctorId, @Valid AvailabilityDtos.CustomHoursRequest request) {
        requireCurrentDoctor(doctorId);
        validateClockTime(request.startTime(), "Custom-hours start time");
        validateClockTime(request.endTime(), "Custom-hours end time");
        if (!request.startTime().isBefore(request.endTime())) {
            throw new BusinessRuleException("Custom-hours start time must be before its end time.");
        }
        DoctorProfile doctor = lockDoctor(doctorId);
        ensureNoExistingException(doctorId, request.exceptionDate());
        ensureNoBookedAppointmentOutsideCustomHours(
                doctorId, request.exceptionDate(), request.startTime(), request.endTime());

        AvailabilityException exception = new AvailabilityException();
        exception.setDoctor(doctor);
        exception.setExceptionDate(request.exceptionDate());
        exception.setExceptionType(AvailabilityExceptionType.CUSTOM_HOURS);
        exception.setStartTime(request.startTime());
        exception.setEndTime(request.endTime());
        exception.setReason(normalizeReason(request.reason()));
        return toExceptionResponse(exceptionRepository.save(exception));
    }

    public AvailabilityDtos.ExceptionResponse getExceptionForDate(
            @NotNull Long doctorId, @NotNull LocalDate date) {
        requireCurrentDoctor(doctorId);
        return exceptionRepository.findByDoctor_IdAndExceptionDate(doctorId, date)
                .map(DoctorAvailabilityService::toExceptionResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Availability exception", doctorId + "/" + date));
    }

    public List<AvailabilityDtos.ExceptionResponse> getExceptionsInRange(
            @NotNull Long doctorId, @NotNull LocalDate startDate, @NotNull LocalDate endDate) {
        if (endDate.isBefore(startDate)) {
            throw new BusinessRuleException("The exception range end date cannot precede its start date.");
        }
        requireCurrentDoctor(doctorId);
        return exceptionRepository
                .findByDoctor_IdAndExceptionDateBetweenOrderByExceptionDateAsc(doctorId, startDate, endDate)
                .stream()
                .map(DoctorAvailabilityService::toExceptionResponse)
                .toList();
    }

    public List<AvailabilityDtos.ScheduleResponse> getPatientWeeklyAvailability(@NotNull Long doctorId) {
        requireCurrentPatient();
        requireBookableDoctor(doctorId);
        return availabilityRepository.findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(doctorId).stream()
                .filter(DoctorAvailability::isActive)
                .map(DoctorAvailabilityService::toScheduleResponse)
                .toList();
    }

    public List<AvailabilityDtos.AvailableSlotResponse> getAvailableSlotsForPatients(
            @NotNull Long doctorId, @NotNull LocalDate date) {
        requireCurrentPatient();
        requireBookableDoctor(doctorId);
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today)) {
            throw new BusinessRuleException("Appointment availability cannot be requested for a past date.");
        }

        AvailabilityException exception = exceptionRepository
                .findByDoctor_IdAndExceptionDate(doctorId, date)
                .orElse(null);
        if (exception != null && exception.getExceptionType() == AvailabilityExceptionType.UNAVAILABLE) {
            return List.of();
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDay = date.plusDays(1).atStartOfDay();
        List<Appointment> reservations = appointmentRepository.findReservedAppointmentsForDoctorOnDate(
                doctorId, dayStart, nextDay);
        List<DoctorAvailability> schedules = availabilityRepository
                .findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(
                        doctorId, date.getDayOfWeek().getValue());
        List<AvailabilityDtos.AvailableSlotResponse> slots = new ArrayList<>();

        for (DoctorAvailability schedule : schedules) {
            LocalTime slotStart = schedule.getStartTime();
            int duration = schedule.getSlotDurationMinutes();
            while (Duration.between(slotStart, schedule.getEndTime()).toMinutes() >= duration) {
                LocalDateTime startAt = date.atTime(slotStart);
                LocalDateTime endAt = startAt.plusMinutes(duration);
                boolean insideCustomHours = exception == null
                        || exception.getExceptionType() != AvailabilityExceptionType.CUSTOM_HOURS
                        || (!slotStart.isBefore(exception.getStartTime())
                                && !endAt.toLocalTime().isAfter(exception.getEndTime()));
                boolean future = !date.equals(today) || startAt.isAfter(now);
                boolean reserved = reservations.stream()
                        .anyMatch(appointment -> appointment.getStartAt().isBefore(endAt)
                                && appointment.getEndAt().isAfter(startAt));
                if (insideCustomHours && future && !reserved) {
                    slots.add(new AvailabilityDtos.AvailableSlotResponse(startAt, endAt));
                }
                slotStart = slotStart.plusMinutes(duration);
            }
        }
        return List.copyOf(slots);
    }

    public int getSlotDurationForAppointment(
            Long doctorId, LocalDateTime startAt, LocalDateTime endAt) {
        if (startAt == null || endAt == null || !startAt.isBefore(endAt)) {
            throw new BusinessRuleException("Appointment start must be before appointment end.");
        }
        int weekday = startAt.getDayOfWeek().getValue();
        LocalDate date = startAt.toLocalDate();
        if (!date.equals(endAt.toLocalDate())) {
            throw new BusinessRuleException("Appointments must start and end on the same local date.");
        }

        AvailabilityException exception = exceptionRepository
                .findByDoctor_IdAndExceptionDate(doctorId, date)
                .orElse(null);
        if (exception != null) {
            if (exception.getExceptionType() == AvailabilityExceptionType.UNAVAILABLE) {
                throw new BusinessRuleException("The doctor is unavailable on the requested date.");
            }
            if (startAt.toLocalTime().isBefore(exception.getStartTime())
                    || endAt.toLocalTime().isAfter(exception.getEndTime())) {
                throw new BusinessRuleException("The appointment is outside the custom-hours interval.");
            }
        }

        List<DoctorAvailability> schedules = availabilityRepository
                .findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(doctorId, weekday);
        List<DoctorAvailability> matches = schedules.stream()
                .filter(schedule -> !startAt.toLocalTime().isBefore(schedule.getStartTime()))
                .filter(schedule -> !endAt.toLocalTime().isAfter(schedule.getEndTime()))
                .toList();
        if (matches.size() != 1) {
            throw new BusinessRuleException(
                    "The requested appointment must be fully contained in exactly one active weekly interval.");
        }

        DoctorAvailability schedule = matches.getFirst();
        int slotDuration = schedule.getSlotDurationMinutes();
        if (startAt.getSecond() != 0 || startAt.getNano() != 0
                || endAt.getSecond() != 0 || endAt.getNano() != 0) {
            throw new BusinessRuleException("Appointment slots must start and end on whole minutes.");
        }
        long requestedMinutes = Duration.between(startAt, endAt).toMinutes();
        if (requestedMinutes != slotDuration
                || Duration.between(startAt, endAt).getSeconds() != requestedMinutes * 60) {
            throw new BusinessRuleException("Appointment duration must equal the selected schedule slot duration.");
        }
        long offsetMinutes = Duration.between(schedule.getStartTime(), startAt.toLocalTime()).toMinutes();
        if (offsetMinutes < 0 || offsetMinutes % slotDuration != 0) {
            throw new BusinessRuleException("Appointment start does not align with the schedule's slot boundaries.");
        }
        return slotDuration;
    }

    private void ensureNoBookedAppointmentOutsideCustomHours(
            Long doctorId, LocalDate date, LocalTime startTime, LocalTime endTime) {
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDay = date.plusDays(1).atStartOfDay();
        LocalDateTime customStart = date.atTime(startTime);
        LocalDateTime customEnd = date.atTime(endTime);
        boolean hasBookingsBefore = customStart.isAfter(dayStart)
                && appointmentRepository.countOverlappingPendingOrConfirmedAppointments(
                        doctorId, dayStart, customStart) > 0;
        boolean hasBookingsAfter = customEnd.isBefore(nextDay)
                && appointmentRepository.countOverlappingPendingOrConfirmedAppointments(
                        doctorId, customEnd, nextDay) > 0;
        if (hasBookingsBefore || hasBookingsAfter) {
            throw new ConflictException("Custom hours cannot invalidate a pending or confirmed appointment.");
        }
    }

    private void ensureNoExistingException(Long doctorId, LocalDate date) {
        if (exceptionRepository.findByDoctor_IdAndExceptionDate(doctorId, date).isPresent()) {
            throw new ConflictException("An availability exception already exists for this doctor and date.");
        }
    }

    private void ensureScheduleChangePreservesAppointments(
            Long doctorId,
            ScheduleInterval previousInterval,
            List<DoctorAvailability> resultingSchedules) {
        if (!previousInterval.active()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        for (Appointment appointment : appointmentRepository.findReservedAppointmentsForDoctor(doctorId, now)) {
            if (!matches(appointment, previousInterval)) {
                continue;
            }
            long resultingMatches = resultingSchedules.stream()
                    .filter(DoctorAvailability::isActive)
                    .filter(schedule -> matches(appointment, ScheduleInterval.from(schedule)))
                    .count();
            if (resultingMatches != 1) {
                throw new ConflictException(
                        "Availability cannot invalidate a pending or confirmed appointment.");
            }
        }
    }

    private static boolean matches(Appointment appointment, ScheduleInterval interval) {
        if (!interval.active()
                || appointment.getStartAt().getDayOfWeek().getValue() != interval.dayOfWeek()
                || !appointment.getStartAt().toLocalDate().equals(appointment.getEndAt().toLocalDate())
                || appointment.getStartAt().getSecond() != 0
                || appointment.getStartAt().getNano() != 0
                || appointment.getEndAt().getSecond() != 0
                || appointment.getEndAt().getNano() != 0
                || appointment.getStartAt().toLocalTime().isBefore(interval.startTime())
                || appointment.getEndAt().toLocalTime().isAfter(interval.endTime())) {
            return false;
        }
        long durationMinutes = Duration.between(appointment.getStartAt(), appointment.getEndAt()).toMinutes();
        long offsetMinutes = Duration.between(
                interval.startTime(), appointment.getStartAt().toLocalTime()).toMinutes();
        return durationMinutes == interval.slotDurationMinutes()
                && Duration.between(appointment.getStartAt(), appointment.getEndAt()).getSeconds()
                        == durationMinutes * 60
                && offsetMinutes >= 0
                && offsetMinutes % interval.slotDurationMinutes() == 0;
    }

    private void ensureNoActiveOverlap(
            List<DoctorAvailability> schedules, Long ignoredId, LocalTime start, LocalTime end) {
        boolean overlaps = schedules.stream()
                .filter(DoctorAvailability::isActive)
                .filter(schedule -> ignoredId == null || !Objects.equals(schedule.getId(), ignoredId))
                .anyMatch(schedule -> start.isBefore(schedule.getEndTime())
                        && end.isAfter(schedule.getStartTime()));
        if (overlaps) {
            throw new ConflictException("Active weekly availability intervals for a doctor cannot overlap.");
        }
    }

    private void validateSchedule(Integer dayOfWeek, LocalTime startTime, LocalTime endTime, int slotDuration) {
        if (dayOfWeek == null || dayOfWeek < 1 || dayOfWeek > 7) {
            throw new BusinessRuleException("Weekday must use ISO numbering from 1 (Monday) to 7 (Sunday).");
        }
        validateClockTime(startTime, "Schedule start time");
        validateClockTime(endTime, "Schedule end time");
        if (!startTime.isBefore(endTime)) {
            throw new BusinessRuleException("Schedule start time must be before its end time.");
        }
        if (slotDuration <= 0 || slotDuration > 65535) {
            throw new BusinessRuleException("Slot duration must be between 1 and 65535 minutes.");
        }
        long intervalMinutes = Duration.between(startTime, endTime).toMinutes();
        if (Duration.between(startTime, endTime).getSeconds() != intervalMinutes * 60
                || intervalMinutes % slotDuration != 0) {
            throw new BusinessRuleException("Schedule duration must be an exact multiple of its slot duration.");
        }
    }

    private void validateClockTime(LocalTime time, String description) {
        if (time == null || time.getSecond() != 0 || time.getNano() != 0) {
            throw new BusinessRuleException(description + " must be specified to whole-minute precision.");
        }
    }

    private void validateWeekday(int dayOfWeek) {
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new BusinessRuleException("Weekday must use ISO numbering from 1 (Monday) to 7 (Sunday).");
        }
    }

    private DoctorProfile requireDoctor(Long doctorId) {
        return doctorProfileRepository.findById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", doctorId));
    }

    private DoctorProfile requireCurrentDoctor(Long doctorId) {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.DOCTOR) {
            throw new AccessDeniedException("Availability access is restricted to doctors.");
        }
        DoctorProfile doctor = requireDoctor(doctorId);
        if (!Objects.equals(doctor.getUser().getId(), currentUser.userId())) {
            throw new AccessDeniedException("The authenticated doctor cannot access this availability.");
        }
        return doctor;
    }

    private AuthenticatedUser requireCurrentPatient() {
        AuthenticatedUser currentUser = currentUserService.requireCurrentUser();
        if (currentUser.role() != UserRole.PATIENT) {
            throw new AccessDeniedException("Doctor discovery is restricted to patients.");
        }
        return currentUser;
    }

    private DoctorProfile requireBookableDoctor(Long doctorId) {
        DoctorProfile doctor = doctorProfileRepository.findWithAccountAndSpecialistById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor profile", doctorId));
        if (!doctor.getUser().isActive()
                || !doctor.isAcceptingAppointments()
                || !doctor.getSpecialist().isActive()) {
            throw new ResourceNotFoundException("Doctor profile", doctorId);
        }
        return doctor;
    }

    private DoctorProfile lockDoctor(Long doctorId) {
        DoctorProfile doctor = entityManager.find(
                DoctorProfile.class, doctorId, LockModeType.PESSIMISTIC_WRITE);
        if (doctor == null) {
            throw new ResourceNotFoundException("Doctor profile", doctorId);
        }
        return doctor;
    }

    private DoctorAvailability requireSchedule(Long availabilityId) {
        return availabilityRepository.findById(availabilityId)
                .orElseThrow(() -> new ResourceNotFoundException("Doctor availability", availabilityId));
    }

    private static String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? null : reason.trim();
    }

    private static AvailabilityDtos.ScheduleResponse toScheduleResponse(DoctorAvailability schedule) {
        return new AvailabilityDtos.ScheduleResponse(
                schedule.getId(),
                schedule.getDoctor().getId(),
                schedule.getDayOfWeek(),
                schedule.getStartTime(),
                schedule.getEndTime(),
                schedule.getSlotDurationMinutes(),
                schedule.isActive(),
                schedule.getCreatedAt(),
                schedule.getUpdatedAt());
    }

    private static AvailabilityDtos.ExceptionResponse toExceptionResponse(AvailabilityException exception) {
        return new AvailabilityDtos.ExceptionResponse(
                exception.getId(),
                exception.getDoctor().getId(),
                exception.getExceptionDate(),
                exception.getExceptionType(),
                exception.getStartTime(),
                exception.getEndTime(),
                exception.getReason(),
                exception.getCreatedAt(),
                exception.getUpdatedAt());
    }

    private record ScheduleInterval(
            int dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            int slotDurationMinutes,
            boolean active) {

        private static ScheduleInterval from(DoctorAvailability schedule) {
            return new ScheduleInterval(
                    schedule.getDayOfWeek(),
                    schedule.getStartTime(),
                    schedule.getEndTime(),
                    schedule.getSlotDurationMinutes(),
                    schedule.isActive());
        }
    }
}
