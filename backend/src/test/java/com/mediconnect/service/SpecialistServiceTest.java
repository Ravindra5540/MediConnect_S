package com.mediconnect.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.repository.SpecialistRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SpecialistServiceTest {

    @Mock
    private SpecialistRepository specialistRepository;

    @Test
    void rejectsDuplicateSpecialistName() {
        SpecialistService service = new SpecialistService(specialistRepository);
        when(specialistRepository.existsByName("Cardiology")).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> service.create(new SpecialistDtos.Request(" Cardiology ", null)));
        verify(specialistRepository).existsByName("Cardiology");
    }
}
