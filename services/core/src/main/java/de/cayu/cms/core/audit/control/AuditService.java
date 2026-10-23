package de.cayu.cms.core.audit.control;

import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEvent;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.UUID;

/**
 * Writes audit events within the caller's transaction, so an event exists exactly when the change does.
 */
@ApplicationScoped
public class AuditService {

    @Inject
    AuditEventRepository auditEventRepository;

    public Uni<Void> record(final AuditAction action, final String entityType, final Object entityId) {
        // user id follows with the login (phase 3)
        final UUID userId = null;
        return this.auditEventRepository.persist(AuditEvent.of(action, entityType, String.valueOf(entityId), userId))
                .replaceWithVoid();
    }
}
