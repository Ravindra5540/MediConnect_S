package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.PatientProfile;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientProfileRepository extends JpaRepository<PatientProfile, Long> {

    @EntityGraph(attributePaths = "user")
    Page<PatientProfile> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Optional<PatientProfile> findWithAccountById(Long id);

    Optional<PatientProfile> findByUser_Id(Long userId);
}
