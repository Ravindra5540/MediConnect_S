package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.Specialist;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpecialistRepository extends JpaRepository<Specialist, Long> {

    Optional<Specialist> findByName(String name);

    boolean existsByName(String name);

    Page<Specialist> findByNameContainingIgnoreCase(String name, Pageable pageable);
}
