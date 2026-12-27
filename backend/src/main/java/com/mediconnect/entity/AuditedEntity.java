package com.mediconnect.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import org.hibernate.annotations.UpdateTimestamp;

@MappedSuperclass
public abstract class AuditedEntity extends BaseEntity {

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false, columnDefinition = "TIMESTAMP")
    private Instant updatedAt;

    protected AuditedEntity() {
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
