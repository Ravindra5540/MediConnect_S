package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.entity.Specialist;
import com.mediconnect.repository.DoctorProfileRepository;
import com.mediconnect.repository.SpecialistRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.hibernate.exception.ConstraintViolationException;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class SpecialistServiceTest {

    @Mock
    private SpecialistRepository specialistRepository;
    @Mock
    private DoctorProfileRepository doctorProfileRepository;

    @Test
    void rejectsDuplicateSpecialistName() {
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);
        when(specialistRepository.existsByName("Cardiology")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> service.create(new SpecialistDtos.Request(" Cardiology ", null)));
        verify(specialistRepository).existsByName("Cardiology");
    }

    @Test
    void preventsDeletingSpecialistAssignedToDoctor() {
        Specialist specialist = new Specialist();
        when(specialistRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(specialist));
        when(doctorProfileRepository.existsBySpecialist_Id(4L)).thenReturn(true);
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);

        assertThrows(ConflictException.class, () -> service.delete(4L));
        verify(specialistRepository, org.mockito.Mockito.never()).delete(specialist);
    }

    @Test
    void mapsConcurrentUniqueNameViolationsToConflictOnCreateAndUpdate() {
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);
        when(specialistRepository.existsByName("Cardiology")).thenReturn(false);
        when(specialistRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Specialist.class)))
                .thenThrow(constraintViolation("uq_specialists_name"));

        assertThrows(ConflictException.class,
                () -> service.create(new SpecialistDtos.Request("Cardiology", null)));

        Specialist existing = new Specialist();
        existing.setName("Neurology");
        when(specialistRepository.findById(9L)).thenReturn(Optional.of(existing));
        when(specialistRepository.existsByName("Cardiology")).thenReturn(false);
        assertThrows(ConflictException.class,
                () -> service.update(9L, new SpecialistDtos.Request("Cardiology", null)));
    }

    @Test
    void doesNotTranslateUnrelatedDatabaseConstraintFailures() {
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);
        DataIntegrityViolationException databaseFailure = constraintViolation("fk_specialist_other");
        when(specialistRepository.existsByName("Cardiology")).thenReturn(false);
        when(specialistRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Specialist.class)))
                .thenThrow(databaseFailure);

        assertSame(databaseFailure, assertThrows(DataIntegrityViolationException.class,
                () -> service.create(new SpecialistDtos.Request("Cardiology", null))));
    }

    @Test
    void concurrentCreatesWithTheSameNameReturnOneConflict() throws Exception {
        CountDownLatch precheckBarrier = new CountDownLatch(2);
        when(specialistRepository.existsByName("Cardiology")).thenAnswer(invocation -> {
            precheckBarrier.countDown();
            if (!precheckBarrier.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent specialist checks did not rendezvous.");
            }
            return false;
        });
        AtomicBoolean firstWrite = new AtomicBoolean(true);
        when(specialistRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(Specialist.class)))
                .thenAnswer(invocation -> {
                    if (firstWrite.compareAndSet(true, false)) {
                        return invocation.getArgument(0);
                    }
                    throw constraintViolation("uq_specialists_name");
                });
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> createSpecialist(service));
            var second = executor.submit(() -> createSpecialist(service));
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void translatesOnlyTheExpectedForeignKeyForDeletion() {
        Specialist specialist = new Specialist();
        when(specialistRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(specialist));
        when(doctorProfileRepository.existsBySpecialist_Id(4L)).thenReturn(false);
        doThrow(constraintViolation("fk_doctor_profiles_specialist"))
                .when(specialistRepository).flush();
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);

        assertThrows(ConflictException.class, () -> service.delete(4L));
    }

    @Test
    void deletionDoesNotTranslateUnrelatedDatabaseConstraintFailures() {
        Specialist specialist = new Specialist();
        DataIntegrityViolationException databaseFailure = constraintViolation("fk_unrelated");
        when(specialistRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(specialist));
        when(doctorProfileRepository.existsBySpecialist_Id(4L)).thenReturn(false);
        doThrow(databaseFailure).when(specialistRepository).flush();
        SpecialistService service = new SpecialistService(specialistRepository, doctorProfileRepository);

        assertSame(databaseFailure, assertThrows(DataIntegrityViolationException.class,
                () -> service.delete(4L)));
    }

    private static DataIntegrityViolationException constraintViolation(String constraintName) {
        return new DataIntegrityViolationException(
                "Database constraint violation",
                new ConstraintViolationException("Database constraint violation", new SQLException(), constraintName));
    }

    private static boolean createSpecialist(SpecialistService service) {
        try {
            service.create(new SpecialistDtos.Request("Cardiology", null));
            return true;
        } catch (ConflictException exception) {
            return false;
        }
    }
}
