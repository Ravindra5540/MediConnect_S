package com.mediconnect.service;

import java.util.Locale;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.DatabaseConstraintViolation;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.User;
import com.mediconnect.entity.enums.UserRole;
import com.mediconnect.repository.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;
import org.springframework.transaction.annotation.Transactional;

@Service
@Validated
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public UserDtos.Response getById(@NotNull Long userId) {
        return toResponse(requireUser(userId));
    }

    public UserDtos.Response getByEmail(@NotBlank @Email String email) {
        String normalizedEmail = normalizeEmail(email);
        return userRepository.findByEmail(normalizedEmail)
                .map(UserService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("User", normalizedEmail));
    }

    public boolean emailExists(@NotBlank @Email String email) {
        return userRepository.existsByEmail(normalizeEmail(email));
    }

    public Page<UserDtos.Response> getByRole(@NotNull UserRole role, @NotNull Pageable pageable) {
        return userRepository.findByRole(role, pageable).map(UserService::toResponse);
    }

    public Page<UserDtos.Response> getActiveByRole(@NotNull UserRole role, @NotNull Pageable pageable) {
        return userRepository.findByActiveTrueAndRole(role, pageable).map(UserService::toResponse);
    }

    @Transactional
    public UserDtos.Response update(@NotNull Long userId, @Valid UserDtos.UpdateRequest request) {
        User user = requireUser(userId);
        String normalizedEmail = normalizeEmail(request.email());
        if (!user.getEmail().equalsIgnoreCase(normalizedEmail) && userRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("A user with this email already exists.");
        }
        user.setEmail(normalizedEmail);
        try {
            return toResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException exception) {
            if (DatabaseConstraintViolation.isViolationOf(exception, "uq_users_email")) {
                throw new ConflictException("A user with this email already exists.");
            }
            throw exception;
        }
    }

    @Transactional
    public UserDtos.Response activate(@NotNull Long userId) {
        return setActive(userId, true);
    }

    @Transactional
    public UserDtos.Response deactivate(@NotNull Long userId) {
        return setActive(userId, false);
    }

    private UserDtos.Response setActive(Long userId, boolean active) {
        User user = requireUser(userId);
        user.setActive(active);
        return toResponse(userRepository.save(user));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    static UserDtos.Response toResponse(User user) {
        return new UserDtos.Response(
                user.getId(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
