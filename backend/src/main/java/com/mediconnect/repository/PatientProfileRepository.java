package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.PatientProfile;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientProfileRepository extends JpaRepository<PatientProfile, Long> {

    @EntityGraph(attributePaths = "user")
    Page<PatientProfile> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = "user")
    @Query("""
            SELECT p
            FROM PatientProfile p
            WHERE (:name IS NULL OR LOWER(p.fullName) LIKE CONCAT('%', LOWER(:name), '%'))
              AND (:email IS NULL OR LOWER(p.user.email) LIKE CONCAT('%', LOWER(:email), '%'))
            """)
    Page<PatientProfile> searchForAdmin(
            @Param("name") String name,
            @Param("email") String email,
            Pageable pageable);

    @EntityGraph(attributePaths = "user")
    Optional<PatientProfile> findWithAccountById(Long id);

    Optional<PatientProfile> findByUser_Id(Long userId);
}
