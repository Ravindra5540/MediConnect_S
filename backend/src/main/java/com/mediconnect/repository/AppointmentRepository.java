package com.mediconnect.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.enums.AppointmentStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    Page<Appointment> findByPatient_IdOrderByStartAtDesc(Long patientId, Pageable pageable);

    Page<Appointment> findByDoctor_IdOrderByStartAtAsc(Long doctorId, Pageable pageable);

    Page<Appointment> findByStatusOrderByStartAtAsc(AppointmentStatus status, Pageable pageable);

    long countByStatus(AppointmentStatus status);

    long countByPatient_IdAndStatus(Long patientId, AppointmentStatus status);

    long countByDoctor_Id(Long doctorId);

    long countByDoctor_IdAndStatus(Long doctorId, AppointmentStatus status);

    long countByDoctor_IdAndStartAtGreaterThanEqualAndStartAtLessThan(
            Long doctorId, LocalDateTime from, LocalDateTime to);

    @Query("""
            SELECT COUNT(a)
            FROM Appointment a
            WHERE a.doctor.id = :doctorId
              AND a.startAt >= :from
              AND a.status IN (
                  com.mediconnect.entity.enums.AppointmentStatus.PENDING,
                  com.mediconnect.entity.enums.AppointmentStatus.CONFIRMED
              )
            """)
    long countUpcomingForDoctor(
            @Param("doctorId") Long doctorId,
            @Param("from") LocalDateTime from);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    List<Appointment> findTop5ByDoctor_IdOrderByCreatedAtDescIdDesc(Long doctorId);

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
    List<Appointment> findReservedAppointmentsForDoctor(
            @Param("doctorId") Long doctorId,
            @Param("from") LocalDateTime from);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    List<Appointment> findTop5ByOrderByCreatedAtDescIdDesc();

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    List<Appointment> findTop5ByPatient_IdOrderByCreatedAtDescIdDesc(Long patientId);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    @Query("""
            SELECT a
            FROM Appointment a
            WHERE (:status IS NULL OR a.status = :status)
              AND (:from IS NULL OR a.startAt >= :from)
              AND (:to IS NULL OR a.startAt <= :to)
              AND (:doctorId IS NULL OR a.doctor.id = :doctorId)
              AND (:patientId IS NULL OR a.patient.id = :patientId)
            ORDER BY a.startAt DESC
            """)
    Page<Appointment> findForAdmin(
            @Param("status") AppointmentStatus status,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("doctorId") Long doctorId,
            @Param("patientId") Long patientId,
            Pageable pageable);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    @Query("""
            SELECT a
            FROM Appointment a
            WHERE a.patient.id = :patientId
              AND (:status IS NULL OR a.status = :status)
              AND (:from IS NULL OR a.startAt >= :from)
              AND (:toExclusive IS NULL OR a.startAt < :toExclusive)
            ORDER BY a.startAt DESC
            """)
    Page<Appointment> findForPatient(
            @Param("patientId") Long patientId,
            @Param("status") AppointmentStatus status,
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive,
            Pageable pageable);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
    Optional<Appointment> findWithParticipantsById(Long id);

    @EntityGraph(attributePaths = {
            "patient", "patient.user", "doctor", "doctor.user", "doctor.specialist"
    })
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
              AND a.startAt < :toExclusive
              AND a.status IN (
                  com.mediconnect.entity.enums.AppointmentStatus.PENDING,
                  com.mediconnect.entity.enums.AppointmentStatus.CONFIRMED
              )
            """)
    List<Appointment> findReservedAppointmentsForDoctorOnDate(
            @Param("doctorId") Long doctorId,
            @Param("from") LocalDateTime from,
            @Param("toExclusive") LocalDateTime toExclusive);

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
