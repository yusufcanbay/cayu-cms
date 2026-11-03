package de.cayu.cms.core.entity;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;

import java.util.UUID;

/**
 * Entity with a time-ordered UUID (v7) as primary key, assigned before the first insert.
 */
@MappedSuperclass
public abstract class UuidEntity extends MainEntity {

    @Id
    private UUID id;

    @PrePersist
    void assignId() {
        if (this.id == null) {
            this.id = UuidCreator.getTimeOrderedEpoch();
        }
    }

    public UUID getId() { return this.id; }
    public void setId(final UUID id) { this.id = id; }
}
