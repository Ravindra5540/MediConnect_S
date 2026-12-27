package com.mediconnect.repository;

import java.util.List;

import com.mediconnect.entity.DoctorAvailability;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DoctorAvailabilityRepository extends JpaRepository<DoctorAvailability, Long> {

    List<DoctorAvailability> findByDoctor_IdOrderByDayOfWeekAscStartTimeAsc(Long doctorId);

    List<DoctorAvailability> findByDoctor_IdAndDayOfWeekOrderByStartTimeAsc(
            Long doctorId, Integer dayOfWeek);

    List<DoctorAvailability> findByDoctor_IdAndDayOfWeekAndActiveTrueOrderByStartTimeAsc(
            Long doctorId, Integer dayOfWeek);
}
