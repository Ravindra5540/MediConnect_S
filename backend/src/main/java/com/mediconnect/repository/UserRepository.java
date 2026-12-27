package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Page<User> findByActiveTrueAndRole(UserRole role, Pageable pageable);

    Page<User> findByRole(UserRole role, Pageable pageable);
}
