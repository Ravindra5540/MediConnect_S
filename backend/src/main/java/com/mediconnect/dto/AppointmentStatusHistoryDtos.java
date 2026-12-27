package com.mediconnect.dto;

import java.time.Instant;

import com.mediconnect.entity.enums.AppointmentStatus;

public final class AppointmentStatusHistoryDtos {

    private AppointmentStatusHistoryDtos() {
    }

    public record Response(
            Long id,
            Long appointmentId,
            AppointmentStatus oldStatus,
            AppointmentStatus newStatus,
            Long changedByUserId,
            String reason,
            Instant createdAt) {
    }
}
