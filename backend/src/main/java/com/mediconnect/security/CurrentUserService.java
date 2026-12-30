package com.mediconnect.security;

import java.util.Objects;

import com.mediconnect.entity.enums.UserRole;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserService {

    public AuthenticatedUser requireCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new AccessDeniedException("Authentication is required.");
        }
        return user;
    }

    public void requireRoleOwnerOrAdmin(UserRole role, Long targetUserId) {
        AuthenticatedUser currentUser = requireCurrentUser();
        if (currentUser.role() != UserRole.ADMIN
                && (currentUser.role() != role || !Objects.equals(currentUser.userId(), targetUserId))) {
            throw new AccessDeniedException("The authenticated user cannot access this resource.");
        }
    }

    public void requireAppointmentOwner(Long patientUserId, Long doctorUserId) {
        AuthenticatedUser currentUser = requireCurrentUser();
        if (currentUser.role() == UserRole.ADMIN) {
            return;
        }
        boolean ownsPatientAppointment = currentUser.role() == UserRole.PATIENT
                && Objects.equals(currentUser.userId(), patientUserId);
        boolean ownsDoctorAppointment = currentUser.role() == UserRole.DOCTOR
                && Objects.equals(currentUser.userId(), doctorUserId);
        if (!ownsPatientAppointment && !ownsDoctorAppointment) {
            throw new AccessDeniedException("The authenticated user cannot access this appointment.");
        }
    }

    public AuthenticatedUser requireActingUser(Long actingUserId) {
        AuthenticatedUser currentUser = requireCurrentUser();
        if (!Objects.equals(currentUser.userId(), actingUserId)) {
            throw new AccessDeniedException("The acting user must match the authenticated user.");
        }
        return currentUser;
    }

    public void requireAdmin() {
        if (requireCurrentUser().role() != UserRole.ADMIN) {
            throw new AccessDeniedException("Administrator access is required.");
        }
    }
}
