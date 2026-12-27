package com.mediconnect.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.enums.AppointmentStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    Page<Appointment> findByPatient_IdOrderByStartAtDesc(Long patientId, Pageable pageable);

    Page<Appointment> findByDoctor_IdOrderByStartAtAsc(Long doctorId, Pageable pageable);

    Page<Appointment> findByStatusOrderByStartAtAsc(AppointmentStatus status, Pageable pageable);

    @Query("""
            SELECT a
            FROM Appointment a
            WHERE a.patient.id = :patientId
              AND a.startAt >= :from
              AND a.status IN (
                  com.mediconnect.entity.enums.AppointmentStatus.PENDING,
                  com.mediconnect.entity.enums.AppointmentStatus.CONFIRMED
              )
            ORDER BY a.startAt ASC
            """)
    Page<Appointment> findUpcomingForPatient(
            @Param("patientId") Long patientId,
            @Param("from") LocalDateTime from,
            Pageable pageable);

    @Query("""
            SELECT a
            FROM Appointment a
            WHERE a.doctor.id = :doctorId
              AND a.startAt >= :from
              AND a.status IN (
                  com.mediconnect.entity.enums.AppointmentStatus.PENDING,
                  com.mediconnect.entity.enums.AppointmentStatus.CONFIRMED
              )
            ORDER BY a.startAt ASC
            """)
    Page<Appointment> findUpcomingForDoctor(
            @Param("doctorId") Long doctorId,
            @Param("from") LocalDateTime from,
            Pageable pageable);

    @Query("""
            SELECT COUNT(a)
            FROM Appointment a
            WHERE a.doctor.id = :doctorId
              AND a.status IN (
                  com.mediconnect.entity.enums.AppointmentStatus.PENDING,
                  com.mediconnect.entity.enums.AppointmentStatus.CONFIRMED
              )
              AND a.startAt < :requestedEnd
              AND a.endAt > :requestedStart
            """)
    long countOverlappingPendingOrConfirmedAppointments(
            @Param("doctorId") Long doctorId,
            @Param("requestedStart") LocalDateTime requestedStart,
            @Param("requestedEnd") LocalDateTime requestedEnd);
}
