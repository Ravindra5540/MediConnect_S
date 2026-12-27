package com.mediconnect.repository;

import java.util.Optional;

import com.mediconnect.entity.DoctorInstruction;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorInstructionRepository extends JpaRepository<DoctorInstruction, Long> {

    Optional<DoctorInstruction> findByAppointment_Id(Long appointmentId);

    boolean existsByAppointment_Id(Long appointmentId);
}
