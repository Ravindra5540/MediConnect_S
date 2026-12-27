package com.mediconnect.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.mediconnect.entity.AvailabilityException;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AvailabilityExceptionRepository extends JpaRepository<AvailabilityException, Long> {

    Optional<AvailabilityException> findByDoctor_IdAndExceptionDate(Long doctorId, LocalDate exceptionDate);

    List<AvailabilityException> findByDoctor_IdAndExceptionDateBetweenOrderByExceptionDateAsc(
            Long doctorId, LocalDate startDate, LocalDate endDate);
}
