package com.mediconnect.repository;

import com.mediconnect.entity.AppointmentStatusHistory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentStatusHistoryRepository extends JpaRepository<AppointmentStatusHistory, Long> {

    Page<AppointmentStatusHistory> findByAppointment_IdOrderByCreatedAtAscIdAsc(
            Long appointmentId, Pageable pageable);
}
