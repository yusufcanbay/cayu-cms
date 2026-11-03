package de.cayu.cms.core.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Version;

/**
 * Common audit columns and optimistic locking for all entities.
 */
@MappedSuperclass
public abstract class MainEntity {

    @Column(name = "date_created")
    private Instant dateCreated;

    @Column(name = "date_modified")
    private Instant dateModified;

    @Version
    private Long version;

    @PrePersist
    public void onCreate() {
        this.dateCreated = Instant.now();
        this.dateModified = Instant.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.dateModified = Instant.now();
    }

    public Instant getDateCreated() { return this.dateCreated; }
    public Instant getDateModified() { return this.dateModified; }
    public Long getVersion() { return this.version; }
}
