package de.cayu.cms.core.audit.entity;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Immutable log entry: who did what to which entity when. Deliberately stores no content (privacy).
 */
@Entity
@Table(name = "audit_event")
public class AuditEvent {

    /** Length of the column {@code label}: a longer name is cut. */
    private static final int LABEL_LENGTH = 200;
    /** At the end of a name that was cut. */
    private static final String CUT = "…";

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(length = 30, nullable = false)
    private AuditAction action;

    /** What kind of thing it is about (stored as its key, e.g. {@code "Page"}). */
    @Convert(converter = AuditEntity.Column.class)
    @Column(name = "entity_type", length = 30, nullable = false)
    private AuditEntity entityType;

    /** Id of the entity as text, so non-UUID keys (e.g. site settings) fit too. */
    @Column(name = "entity_id", length = 100, nullable = false)
    private String entityId;

    /** Readable name at the time, e.g. the page title — kept when the entity is deleted. */
    @Column(length = LABEL_LENGTH)
    private String label;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    public static AuditEvent of(final AuditAction action, final AuditEntity entityType, final String entityId, final UUID userId) {
        return of(action, entityType, entityId, null, userId);
    }

    public static AuditEvent of(final AuditAction action, final AuditEntity entityType, final String entityId, final String label,
                                final UUID userId) {
        final AuditEvent event = new AuditEvent();
        event.action = action;
        event.entityType = entityType;
        event.entityId = entityId;
        if (label == null || label.length() <= LABEL_LENGTH) {
            event.label = label;
        } else {
            event.label = label.substring(0, LABEL_LENGTH - CUT.length()) + CUT;
        }
        event.userId = userId;
        return event;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UuidCreator.getTimeOrderedEpoch();
        }
        this.occurredAt = Instant.now();
    }

    public UUID getId() { return this.id; }
    public AuditAction getAction() { return this.action; }
    public AuditEntity getEntityType() { return this.entityType; }
    public String getEntityId() { return this.entityId; }
    public String getLabel() { return this.label; }
    public UUID getUserId() { return this.userId; }
    public Instant getOccurredAt() { return this.occurredAt; }
}
