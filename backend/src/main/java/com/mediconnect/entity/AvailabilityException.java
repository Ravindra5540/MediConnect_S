package com.mediconnect.entity;

import java.time.LocalDate;
import java.time.LocalTime;

import com.mediconnect.entity.enums.AvailabilityExceptionType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Entity
@Table(name = "availability_exceptions",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_availability_exceptions_doctor_date",
                columnNames = {"doctor_id", "exception_date"}),
        indexes = @Index(name = "idx_availability_exceptions_date", columnList = "exception_date"))
public class AvailabilityException extends AuditedEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id", nullable = false)
    private DoctorProfile doctor;

    @NotNull
    @Column(name = "exception_date", nullable = false)
    private LocalDate exceptionDate;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "exception_type", nullable = false, columnDefinition = "ENUM('UNAVAILABLE','CUSTOM_HOURS')")
    private AvailabilityExceptionType exceptionType;

    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Size(max = 500)
    @Column(name = "reason", length = 500)
    private String reason;

    public AvailabilityException() {
    }

    public DoctorProfile getDoctor() {
        return doctor;
    }

    public void setDoctor(DoctorProfile doctor) {
        this.doctor = doctor;
    }

    public LocalDate getExceptionDate() {
        return exceptionDate;
    }

    public void setExceptionDate(LocalDate exceptionDate) {
        this.exceptionDate = exceptionDate;
    }

    public AvailabilityExceptionType getExceptionType() {
        return exceptionType;
    }

    public void setExceptionType(AvailabilityExceptionType exceptionType) {
        this.exceptionType = exceptionType;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
