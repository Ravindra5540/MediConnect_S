package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.PatientProfile;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientProfileRepository extends JpaRepository<PatientProfile, Long> {

    Optional<PatientProfile> findByUser_Id(Long userId);
}
