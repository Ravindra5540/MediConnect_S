package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

import java.sql.SQLException;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.User;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void updateNormalizesEmailWithoutExposingPasswordHash() {
        User user = org.mockito.Mockito.mock(User.class);
        java.util.concurrent.atomic.AtomicReference<String> email =
                new java.util.concurrent.atomic.AtomicReference<>("old@example.com");
        when(user.getEmail()).thenAnswer(invocation -> email.get());
        doAnswer(invocation -> {
            email.set(invocation.getArgument(0));
            return null;
        }).when(user).setEmail(org.mockito.ArgumentMatchers.anyString());
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        UserDtos.Response response = userService.update(7L, new UserDtos.UpdateRequest(" NEW@Example.com "));

        verify(user).setEmail("new@example.com");
        assertEquals("new@example.com", response.email());
        org.junit.jupiter.api.Assertions.assertFalse(
                java.util.Arrays.stream(response.getClass().getRecordComponents())
                        .anyMatch(component -> component.getName().toLowerCase().contains("password")));
    }

    @Test
    void updateRejectsDuplicateEmail() {
        User user = org.mockito.Mockito.mock(User.class);
        when(user.getEmail()).thenReturn("old@example.com");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> userService.update(7L, new UserDtos.UpdateRequest("taken@example.com")));
    }

    @Test
    void updateMapsConcurrentEmailUniqueViolationToConflict() {
        User user = org.mockito.Mockito.mock(User.class);
        DataIntegrityViolationException databaseFailure = uniqueViolation("uq_users_email");
        when(user.getEmail()).thenReturn("old@example.com");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(user)).thenThrow(databaseFailure);

        ConflictException conflict = assertThrows(ConflictException.class,
                () -> userService.update(7L, new UserDtos.UpdateRequest("taken@example.com")));

        assertEquals("A user with this email already exists.", conflict.getMessage());
    }

    @Test
    void updateDoesNotTranslateUnrelatedDatabaseConstraintFailures() {
        User user = org.mockito.Mockito.mock(User.class);
        DataIntegrityViolationException databaseFailure = uniqueViolation("fk_user_profile");
        when(user.getEmail()).thenReturn("old@example.com");
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmail("taken@example.com")).thenReturn(false);
        when(userRepository.saveAndFlush(user)).thenThrow(databaseFailure);

        assertSame(databaseFailure, assertThrows(DataIntegrityViolationException.class,
                () -> userService.update(7L, new UserDtos.UpdateRequest("taken@example.com"))));
    }

    @Test
    void concurrentUpdatesWithTheSameEmailReturnOneConflict() throws Exception {
        User firstUser = org.mockito.Mockito.mock(User.class);
        User secondUser = org.mockito.Mockito.mock(User.class);
        when(firstUser.getEmail()).thenReturn("first@example.com");
        when(secondUser.getEmail()).thenReturn("second@example.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(firstUser));
        when(userRepository.findById(2L)).thenReturn(Optional.of(secondUser));

        CountDownLatch precheckBarrier = new CountDownLatch(2);
        when(userRepository.existsByEmail("shared@example.com")).thenAnswer(invocation -> {
            precheckBarrier.countDown();
            if (!precheckBarrier.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent email checks did not rendezvous.");
            }
            return false;
        });
        AtomicBoolean firstWrite = new AtomicBoolean(true);
        when(userRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(User.class)))
                .thenAnswer(invocation -> {
                    if (firstWrite.compareAndSet(true, false)) {
                        return invocation.getArgument(0);
                    }
                    throw uniqueViolation("uq_users_email");
                });

        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> updateEmail(1L));
            var second = executor.submit(() -> updateEmail(2L));
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean updateEmail(Long userId) {
        try {
            userService.update(userId, new UserDtos.UpdateRequest("shared@example.com"));
            return true;
        } catch (ConflictException exception) {
            return false;
        }
    }

    private static DataIntegrityViolationException uniqueViolation(String constraintName) {
        return new DataIntegrityViolationException(
                "Database constraint violation",
                new ConstraintViolationException("Database constraint violation", new SQLException(), constraintName));
    }
}
