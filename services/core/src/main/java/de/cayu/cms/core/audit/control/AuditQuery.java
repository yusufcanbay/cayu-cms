package de.cayu.cms.core.audit.control;

import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;

/**
 * What the log shows: entries whose name or person contains {@code text} (empty: all), of one kind and one action (null: all), sorted by the
 * time or by the person.
 */
public record AuditQuery(String text, AuditEntity type, AuditAction action, boolean byPerson, boolean ascending) {
}
