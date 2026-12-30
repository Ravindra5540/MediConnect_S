package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.Specialist;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpecialistRepository extends JpaRepository<Specialist, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Specialist s WHERE s.id = :specialistId")
    Optional<Specialist> findByIdForUpdate(@Param("specialistId") Long specialistId);

    Optional<Specialist> findByName(String name);

    boolean existsByName(String name);

    Page<Specialist> findByActiveTrue(Pageable pageable);

    Page<Specialist> findByNameContainingIgnoreCase(String name, Pageable pageable);
}
