package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.DoctorProfile;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DoctorProfileRepository extends JpaRepository<DoctorProfile, Long> {

    @EntityGraph(attributePaths = {"user", "specialist"})
    Page<DoctorProfile> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"user", "specialist"})
    @Query("""
            SELECT d
            FROM DoctorProfile d
            WHERE (:name IS NULL OR LOWER(d.fullName) LIKE CONCAT('%', LOWER(:name), '%'))
              AND (:specialistId IS NULL OR d.specialist.id = :specialistId)
            """)
    Page<DoctorProfile> searchForAdmin(
            @Param("name") String name,
            @Param("specialistId") Long specialistId,
            Pageable pageable);

    @EntityGraph(attributePaths = {"user", "specialist"})
    Optional<DoctorProfile> findWithAccountAndSpecialistById(Long id);

    @EntityGraph(attributePaths = "specialist")
    Optional<DoctorProfile> findByUser_Id(Long userId);

    boolean existsBySpecialist_Id(Long specialistId);

    long countBySpecialist_IdAndSpecialist_ActiveTrueAndUser_ActiveTrueAndAcceptingAppointmentsTrue(
            Long specialistId);

    @EntityGraph(attributePaths = "specialist")
    Page<DoctorProfile> findBySpecialist_IdAndSpecialist_ActiveTrueAndUser_ActiveTrueAndAcceptingAppointmentsTrue(
            Long specialistId, Pageable pageable);

    @EntityGraph(attributePaths = "specialist")
    Page<DoctorProfile> findByUser_ActiveTrueAndSpecialist_ActiveTrueAndAcceptingAppointmentsTrue(
            Pageable pageable);

    @EntityGraph(attributePaths = "specialist")
    Page<DoctorProfile> findByFullNameContainingIgnoreCaseAndUser_ActiveTrue(
            String name, Pageable pageable);
}
