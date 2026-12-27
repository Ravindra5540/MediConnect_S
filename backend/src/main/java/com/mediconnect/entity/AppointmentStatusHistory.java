package com.mediconnect.entity;

import com.mediconnect.entity.enums.AppointmentStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Entity
@Table(name = "appointment_status_history", indexes = {
        @Index(name = "idx_appointment_status_history_appointment", columnList = "appointment_id, created_at"),
        @Index(name = "idx_appointment_status_history_user", columnList = "changed_by_user_id, created_at")
})
public class AppointmentStatusHistory extends BaseEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", nullable = false)
    private Appointment appointment;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", columnDefinition = "ENUM('PENDING','CONFIRMED','REJECTED','COMPLETED','CANCELLED')")
    private AppointmentStatus oldStatus;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, columnDefinition = "ENUM('PENDING','CONFIRMED','REJECTED','COMPLETED','CANCELLED')")
    private AppointmentStatus newStatus;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by_user_id", nullable = false)
    private User changedBy;

    @Size(max = 1000)
    @Column(name = "reason", length = 1000)
    private String reason;

    public AppointmentStatusHistory() {
    }

    public Appointment getAppointment() {
        return appointment;
    }

    public void setAppointment(Appointment appointment) {
        this.appointment = appointment;
    }

    public AppointmentStatus getOldStatus() {
        return oldStatus;
    }

    public void setOldStatus(AppointmentStatus oldStatus) {
        this.oldStatus = oldStatus;
    }

    public AppointmentStatus getNewStatus() {
        return newStatus;
    }

    public void setNewStatus(AppointmentStatus newStatus) {
        this.newStatus = newStatus;
    }

    public User getChangedBy() {
        return changedBy;
    }

    public void setChangedBy(User changedBy) {
        this.changedBy = changedBy;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
