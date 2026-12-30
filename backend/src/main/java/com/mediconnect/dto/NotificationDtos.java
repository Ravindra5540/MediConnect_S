package com.mediconnect.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record CreateRequest(
            @NotNull Long userId,
            @NotBlank @Size(max = 64) String notificationType,
            @NotBlank @Size(max = 200) String title,
            @NotBlank String message,
            Long relatedAppointmentId) {
    }

    public record Response(
            Long id,
            Long userId,
            String notificationType,
            String title,
            String message,
            Long relatedAppointmentId,
            boolean read,
            Instant createdAt,
            Instant readAt) {
    }

    public record MarkAllReadResponse(int updatedCount) {
    }
}
