package com.mediconnect.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.mediconnect.common.exception.BusinessRuleException;
import com.mediconnect.dto.AppointmentDtos;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.security.AuthenticatedUser;
import com.mediconnect.service.AppointmentService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "security.jwt.secret=a-test-signing-key-with-at-least-32-bytes"
})
class AppointmentBookingConcurrencyIT {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final LocalTime SCHEDULE_START = LocalTime.of(9, 0);
    private static final LocalTime SCHEDULE_END = LocalTime.of(11, 0);

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private AppointmentService appointmentService;

    private TransactionTemplate transactionTemplate;
    private Long specialistId;
    private Long doctorUserId;
    private Long doctorProfileId;
    private Long firstPatientUserId;
    private Long firstPatientProfileId;
    private Long secondPatientUserId;
    private Long secondPatientProfileId;
    private Long availabilityId;
    private LocalDateTime requestedStart;
    private LocalDateTime requestedEnd;

    @BeforeEach
    void createIsolatedTestRecords() {
        assertNotNull(System.getenv("DB_USERNAME"), "DB_USERNAME must be set for this MySQL integration test.");
        assertFalse(System.getenv("DB_USERNAME").isBlank(), "DB_USERNAME must not be blank.");
        assertNotNull(System.getenv("DB_PASSWORD"), "DB_PASSWORD must be set for this MySQL integration test.");
        assertFalse(System.getenv("DB_PASSWORD").isBlank(), "DB_PASSWORD must not be blank.");

        assertEquals("mediconnect", jdbcTemplate.queryForObject("SELECT DATABASE()", String.class));
        String serverVersion = jdbcTemplate.queryForObject("SELECT VERSION()", String.class);
        assertNotNull(serverVersion);
        assertTrue(serverVersion.startsWith("8."), "The integration test requires MySQL 8.");
        assertEquals(8L, jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_name IN (
                    'users', 'specialists', 'patient_profiles', 'doctor_profiles',
                    'doctor_availability', 'appointments', 'appointment_status_history', 'notifications'
                  )
                """, Long.class), "The existing application tables must already be present.");

        transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        LocalDate appointmentDate = LocalDate.now(IST).plusDays(14);
        requestedStart = appointmentDate.atTime(10, 0);
        requestedEnd = requestedStart.plusMinutes(30);
        String suffix = UUID.randomUUID().toString().replace("-", "");

        transactionTemplate.executeWithoutResult(status -> {
            specialistId = insertAndGetId(
                    "INSERT INTO specialists (name, description, is_active) VALUES (?, ?, TRUE)",
                    "Concurrency IT " + suffix, "Isolated concurrency test fixture");
            doctorUserId = insertUser("doctor-" + suffix + "@example.test", "DOCTOR", suffix);
            doctorProfileId = insertAndGetId("""
                    INSERT INTO doctor_profiles
                        (user_id, specialist_id, full_name, phone, qualification, experience_years,
                         is_accepting_appointments)
                    VALUES (?, ?, ?, ?, ?, 0, TRUE)
                    """,
                    doctorUserId, specialistId, "Concurrency IT Doctor", "0000000001", "Test qualification");

            firstPatientUserId = insertUser("patient-a-" + suffix + "@example.test", "PATIENT", suffix);
            firstPatientProfileId = insertAndGetId("""
                    INSERT INTO patient_profiles (user_id, full_name, phone)
                    VALUES (?, ?, ?)
                    """,
                    firstPatientUserId, "Concurrency IT Patient A", "0000000002");
            secondPatientUserId = insertUser("patient-b-" + suffix + "@example.test", "PATIENT", suffix);
            secondPatientProfileId = insertAndGetId("""
                    INSERT INTO patient_profiles (user_id, full_name, phone)
                    VALUES (?, ?, ?)
                    """,
                    secondPatientUserId, "Concurrency IT Patient B", "0000000003");

            availabilityId = insertAndGetId("""
                    INSERT INTO doctor_availability
                        (doctor_id, day_of_week, start_time, end_time, slot_duration_minutes, is_active)
                    VALUES (?, ?, ?, ?, 30, TRUE)
                    """,
                    doctorProfileId,
                    appointmentDate.getDayOfWeek().getValue(),
                    java.sql.Time.valueOf(SCHEDULE_START),
                    java.sql.Time.valueOf(SCHEDULE_END));
        });
    }

    @AfterEach
    void removeOnlyIsolatedTestRecords() {
        if (specialistId == null || doctorUserId == null || doctorProfileId == null
                || firstPatientUserId == null || firstPatientProfileId == null
                || secondPatientUserId == null || secondPatientProfileId == null
                || availabilityId == null || requestedStart == null || requestedEnd == null) {
            return;
        }

        transactionTemplate.executeWithoutResult(status -> {
            List<Long> appointmentIds = jdbcTemplate.query("""
                    SELECT id
                    FROM appointments
                    WHERE doctor_id = ?
                      AND patient_id IN (?, ?)
                      AND start_at = ?
                      AND end_at = ?
                    """,
                    (resultSet, rowNumber) -> resultSet.getLong("id"),
                    doctorProfileId,
                    firstPatientProfileId,
                    secondPatientProfileId,
                    requestedStart,
                    requestedEnd);

            for (Long appointmentId : appointmentIds) {
                jdbcTemplate.update(
                        "DELETE FROM appointment_status_history WHERE appointment_id = ?", appointmentId);
                jdbcTemplate.update(
                        "DELETE FROM notifications WHERE related_appointment_id = ?", appointmentId);
            }
            jdbcTemplate.update(
                    "DELETE FROM notifications WHERE user_id IN (?, ?, ?)",
                    doctorUserId, firstPatientUserId, secondPatientUserId);
            for (Long appointmentId : appointmentIds) {
                jdbcTemplate.update("DELETE FROM appointments WHERE id = ?", appointmentId);
            }

            jdbcTemplate.update("DELETE FROM doctor_availability WHERE id = ?", availabilityId);
            jdbcTemplate.update("DELETE FROM patient_profiles WHERE id IN (?, ?)",
                    firstPatientProfileId, secondPatientProfileId);
            jdbcTemplate.update("DELETE FROM doctor_profiles WHERE id = ?", doctorProfileId);
            jdbcTemplate.update("DELETE FROM specialists WHERE id = ?", specialistId);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?)",
                    doctorUserId, firstPatientUserId, secondPatientUserId);

            assertNoRows("SELECT COUNT(*) FROM appointments WHERE doctor_id = ?", doctorProfileId);
            assertNoRows("SELECT COUNT(*) FROM doctor_availability WHERE id = ?", availabilityId);
            assertNoRows("SELECT COUNT(*) FROM patient_profiles WHERE id IN (?, ?)",
                    firstPatientProfileId, secondPatientProfileId);
            assertNoRows("SELECT COUNT(*) FROM doctor_profiles WHERE id = ?", doctorProfileId);
            assertNoRows("SELECT COUNT(*) FROM specialists WHERE id = ?", specialistId);
            assertNoRows("SELECT COUNT(*) FROM users WHERE id IN (?, ?, ?)",
                    doctorUserId, firstPatientUserId, secondPatientUserId);
            for (Long appointmentId : appointmentIds) {
                assertNoRows("SELECT COUNT(*) FROM appointment_status_history WHERE appointment_id = ?",
                        appointmentId);
                assertNoRows("SELECT COUNT(*) FROM notifications WHERE related_appointment_id = ?",
                        appointmentId);
            }
        });
    }

    @Test
    void simultaneousOverlappingBookingsAllowExactlyOnePendingAppointment() throws Exception {
        assertTrue(org.springframework.aop.support.AopUtils.isAopProxy(appointmentService),
                "AppointmentService must be invoked through Spring's transaction proxy.");

        CountDownLatch transactionsReady = new CountDownLatch(2);
        CountDownLatch startBookings = new CountDownLatch(1);
        AtomicLong firstConnectionId = new AtomicLong(-1);
        AtomicLong secondConnectionId = new AtomicLong(-1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<BookingAttempt> firstBooking = executor.submit(() -> attemptBooking(
                    firstPatientUserId, transactionsReady, startBookings, firstConnectionId));
            Future<BookingAttempt> secondBooking = executor.submit(() -> attemptBooking(
                    secondPatientUserId, transactionsReady, startBookings, secondConnectionId));

            assertTrue(transactionsReady.await(20, TimeUnit.SECONDS),
                    "Both independent MySQL transactions must be ready before releasing the requests.");
            assertNotNull(firstConnectionId.get());
            assertNotNull(secondConnectionId.get());
            assertTrue(firstConnectionId.get() > 0 && secondConnectionId.get() > 0);
            assertEquals(2, Set.of(firstConnectionId.get(), secondConnectionId.get()).size(),
                    "Each request must hold a distinct MySQL connection and transaction.");

            startBookings.countDown();
            BookingAttempt first = firstBooking.get(30, TimeUnit.SECONDS);
            BookingAttempt second = secondBooking.get(30, TimeUnit.SECONDS);
            List<BookingAttempt> attempts = List.of(first, second);

            assertEquals(1, attempts.stream().filter(BookingAttempt::succeeded).count(),
                    "Exactly one concurrent booking must succeed.");
            assertEquals(1, attempts.stream().filter(BookingAttempt::rejected).count(),
                    "The other booking must be rejected as a slot conflict.");
            assertTrue(attempts.stream()
                    .filter(BookingAttempt::rejected)
                    .anyMatch(attempt -> attempt.rejectionMessage().contains("already reserved")));
            attempts.forEach(attempt -> assertNull(
                    attempt.unexpectedFailure(),
                    () -> "Booking failed unexpectedly: " + attempt.unexpectedFailure()));

            assertEquals(1L, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*)
                    FROM appointments
                    WHERE doctor_id = ?
                      AND patient_id IN (?, ?)
                      AND start_at = ?
                      AND end_at = ?
                      AND status = 'PENDING'
                    """,
                    Long.class,
                    doctorProfileId,
                    firstPatientProfileId,
                    secondPatientProfileId,
                    requestedStart,
                    requestedEnd));
        } finally {
            startBookings.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Booking worker threads should terminate after the test.");
        }
    }

    private BookingAttempt attemptBooking(
            Long patientUserId,
            CountDownLatch transactionsReady,
            CountDownLatch startBookings,
            AtomicLong connectionId) {
        try {
            AppointmentDtos.Response response = transactionTemplate.execute(status -> {
                if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                    throw new IllegalStateException("A booking worker did not start a database transaction.");
                }
                Long currentConnectionId = jdbcTemplate.queryForObject(
                        "SELECT CONNECTION_ID()", Long.class);
                connectionId.set(currentConnectionId);
                transactionsReady.countDown();
                try {
                    if (!startBookings.await(20, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting to release concurrent bookings.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Booking worker was interrupted.", exception);
                }
                return asPatient(patientUserId, () -> appointmentService.book(
                        patientUserId, new AppointmentDtos.BookRequest(
                                doctorProfileId, requestedStart, requestedEnd,
                                "Concurrency integration test", null)));
            });
            return new BookingAttempt(response, null, null);
        } catch (BusinessRuleException exception) {
            return new BookingAttempt(null, exception.getMessage(), null);
        } catch (RuntimeException exception) {
            return new BookingAttempt(null, null, exception);
        }
    }

    private Long insertUser(String email, String role, String suffix) {
        return insertAndGetId("""
                INSERT INTO users (email, password_hash, role, is_active)
                VALUES (?, ?, ?, TRUE)
                """,
                email, "integration-test-unusable-" + suffix, role);
    }

    private Long insertAndGetId(String sql, Object... parameters) {
        jdbcTemplate.update(sql, parameters);
        return jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void assertNoRows(String sql, Object... parameters) {
        assertEquals(0L, jdbcTemplate.queryForObject(sql, Long.class, parameters));
    }

    private static <T> T asPatient(Long userId, java.util.concurrent.Callable<T> operation) {
        var context = SecurityContextHolder.createEmptyContext();
        AuthenticatedUser principal = new AuthenticatedUser(
                userId, "integration-patient@example.test", UserRole.PATIENT);
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_PATIENT"))));
        SecurityContextHolder.setContext(context);
        try {
            return operation.call();
        } catch (Exception exception) {
            if (exception instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException(exception);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private record BookingAttempt(
            AppointmentDtos.Response response,
            String rejectionMessage,
            RuntimeException unexpectedFailure) {

        boolean succeeded() {
            return response != null;
        }

        boolean rejected() {
            return rejectionMessage != null;
        }
    }
}
