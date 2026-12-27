package com.mediconnect.service;

import com.mediconnect.common.exception.ConflictException;
import com.mediconnect.common.exception.ResourceNotFoundException;
import com.mediconnect.dto.SpecialistDtos;
import com.mediconnect.entity.Specialist;
import com.mediconnect.repository.SpecialistRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@Transactional(readOnly = true)
public class SpecialistService {

    private final SpecialistRepository specialistRepository;

    public SpecialistService(SpecialistRepository specialistRepository) {
        this.specialistRepository = specialistRepository;
    }

    @Transactional
    public SpecialistDtos.Response create(@Valid SpecialistDtos.Request request) {
        String name = normalizeName(request.name());
        if (specialistRepository.existsByName(name)) {
            throw new ConflictException("A specialist with this name already exists.");
        }
        Specialist specialist = new Specialist();
        specialist.setName(name);
        specialist.setDescription(normalizeDescription(request.description()));
        return toResponse(specialistRepository.save(specialist));
    }

    public SpecialistDtos.Response getById(@NotNull Long specialistId) {
        return specialistRepository.findById(specialistId)
                .map(SpecialistService::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Specialist", specialistId));
    }

    public Page<SpecialistDtos.Response> getAll(@NotNull Pageable pageable) {
        return specialistRepository.findAll(pageable).map(SpecialistService::toResponse);
    }

    public Page<SpecialistDtos.Response> search(String name, @NotNull Pageable pageable) {
        if (name == null || name.isBlank()) {
            return getAll(pageable);
        }
        return specialistRepository.findByNameContainingIgnoreCase(name.trim(), pageable)
                .map(SpecialistService::toResponse);
    }

    @Transactional
    public SpecialistDtos.Response update(
            @NotNull Long specialistId, @Valid SpecialistDtos.Request request) {
        Specialist specialist = requireSpecialist(specialistId);
        String name = normalizeName(request.name());
        if (!specialist.getName().equalsIgnoreCase(name) && specialistRepository.existsByName(name)) {
            throw new ConflictException("A specialist with this name already exists.");
        }
        specialist.setName(name);
        specialist.setDescription(normalizeDescription(request.description()));
        return toResponse(specialistRepository.save(specialist));
    }

    @Transactional
    public SpecialistDtos.Response activate(@NotNull Long specialistId) {
        return setActive(specialistId, true);
    }

    @Transactional
    public SpecialistDtos.Response deactivate(@NotNull Long specialistId) {
        return setActive(specialistId, false);
    }

    private SpecialistDtos.Response setActive(Long specialistId, boolean active) {
        Specialist specialist = requireSpecialist(specialistId);
        specialist.setActive(active);
        return toResponse(specialistRepository.save(specialist));
    }

    private Specialist requireSpecialist(Long id) {
        return specialistRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Specialist", id));
    }

    private static String normalizeName(String name) {
        return name.trim();
    }

    private static String normalizeDescription(String description) {
        return description == null || description.isBlank() ? null : description.trim();
    }

    private static SpecialistDtos.Response toResponse(Specialist specialist) {
        return new SpecialistDtos.Response(
                specialist.getId(),
                specialist.getName(),
                specialist.getDescription(),
                specialist.isActive(),
                specialist.getCreatedAt(),
                specialist.getUpdatedAt());
    }
}
