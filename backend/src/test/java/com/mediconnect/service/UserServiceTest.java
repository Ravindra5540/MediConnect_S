package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

import java.util.Optional;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.UserDtos;
import com.mediconnect.entity.User;
import com.mediconnect.repository.UserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
        when(userRepository.save(user)).thenReturn(user);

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
}
