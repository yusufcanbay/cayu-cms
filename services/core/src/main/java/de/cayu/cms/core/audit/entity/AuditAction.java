package de.cayu.cms.core.audit.entity;

/**
 * What happened to an entity.
 */
public enum AuditAction {
    CREATED,
    UPDATED,
    PUBLISHED,
    UNPUBLISHED,
    RESTORED,
    DELETED
}
