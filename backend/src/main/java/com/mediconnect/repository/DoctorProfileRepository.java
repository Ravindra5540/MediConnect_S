package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.DoctorProfile;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorProfileRepository extends JpaRepository<DoctorProfile, Long> {

    @EntityGraph(attributePaths = {"user", "specialist"})
    Page<DoctorProfile> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"user", "specialist"})
    Optional<DoctorProfile> findWithAccountAndSpecialistById(Long id);

    @EntityGraph(attributePaths = "specialist")
    Optional<DoctorProfile> findByUser_Id(Long userId);

    boolean existsBySpecialist_Id(Long specialistId);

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
