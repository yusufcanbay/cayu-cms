package de.cayu.cms.core.audit.boundary;

import de.cayu.cms.core.audit.entity.AuditAction;

import java.time.Instant;
import java.util.UUID;

/**
 * One entry of the log. {@code label} = name of the entity at the time; {@code userName} null for the admin token or
 * a removed person.
 */
public record AuditEventDto(
        UUID id,
        AuditAction action,
        String entityType,
        String entityId,
        String label,
        UUID userId,
        String userName,
        Instant occurredAt
) {
}
