package com.mediconnect.repository;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.lang.reflect.Method;
import java.util.Map;

import com.mediconnect.entity.Appointment;
import com.mediconnect.entity.AppointmentStatusHistory;
import com.mediconnect.entity.AvailabilityException;
import com.mediconnect.entity.DoctorAvailability;
import com.mediconnect.entity.DoctorInstruction;
import com.mediconnect.entity.DoctorProfile;
import com.mediconnect.entity.Notification;
import com.mediconnect.entity.PatientProfile;
import com.mediconnect.entity.RefreshToken;
import com.mediconnect.entity.Specialist;
import com.mediconnect.entity.User;

import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.parser.PartTree;

class RepositoryDerivedMethodTest {

    private static final Map<Class<?>, Class<?>> REPOSITORIES = Map.ofEntries(
            Map.entry(UserRepository.class, User.class),
            Map.entry(SpecialistRepository.class, Specialist.class),
            Map.entry(PatientProfileRepository.class, PatientProfile.class),
            Map.entry(DoctorProfileRepository.class, DoctorProfile.class),
            Map.entry(DoctorAvailabilityRepository.class, DoctorAvailability.class),
            Map.entry(AvailabilityExceptionRepository.class, AvailabilityException.class),
            Map.entry(AppointmentRepository.class, Appointment.class),
            Map.entry(DoctorInstructionRepository.class, DoctorInstruction.class),
            Map.entry(NotificationRepository.class, Notification.class),
            Map.entry(RefreshTokenRepository.class, RefreshToken.class),
            Map.entry(AppointmentStatusHistoryRepository.class, AppointmentStatusHistory.class));

    @Test
    void allDerivedRepositoryMethodsResolveAgainstEntityProperties() {
        REPOSITORIES.forEach((repository, entity) -> {
            for (Method method : repository.getDeclaredMethods()) {
                if (method.getAnnotation(Query.class) == null) {
                    assertDoesNotThrow(
                            () -> new PartTree(method.getName(), entity),
                            () -> repository.getSimpleName() + "." + method.getName());
                }
            }
        });
    }
}
