package com.mediconnect.service;

import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.AppointmentStatusHistoryDtos;
import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.AppointmentStatusHistory;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.AppointmentStatus;
import com.mediconnect.repository.AppointmentStatusHistoryRepository;
import com.mediconnect.repository.UserRepository;

import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class AppointmentStatusHistoryService {

    private final AppointmentStatusHistoryRepository historyRepository;
    private final UserRepository userRepository;

    public AppointmentStatusHistoryService(
            AppointmentStatusHistoryRepository historyRepository,
            UserRepository userRepository) {
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public AppointmentStatusHistoryDtos.Response recordStatusChange(
            Appointment appointment,
            AppointmentStatus oldStatus,
            @NotNull AppointmentStatus newStatus,
            @NotNull Long changedByUserId,
            String reason) {
        User changedBy = userRepository.findById(changedByUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", changedByUserId));
        AppointmentStatusHistory history = new AppointmentStatusHistory();
        history.setAppointment(appointment);
        history.setOldStatus(oldStatus);
        history.setNewStatus(newStatus);
        history.setChangedBy(changedBy);
        history.setReason(reason == null || reason.isBlank() ? null : reason.trim());
        return toResponse(historyRepository.save(history));
    }

    public Page<AppointmentStatusHistoryDtos.Response> getForAppointment(
            @NotNull Long appointmentId, @NotNull Pageable pageable) {
        return historyRepository.findByAppointment_IdOrderByCreatedAtAscIdAsc(appointmentId, pageable)
                .map(AppointmentStatusHistoryService::toResponse);
    }

    private static AppointmentStatusHistoryDtos.Response toResponse(AppointmentStatusHistory history) {
        return new AppointmentStatusHistoryDtos.Response(
                history.getId(),
                history.getAppointment().getId(),
                history.getOldStatus(),
                history.getNewStatus(),
                history.getChangedBy().getId(),
                history.getReason(),
                history.getCreatedAt());
    }
}
