package de.cayu.cms.core.audit.control;

import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEvent;
import de.cayu.cms.core.auth.control.CurrentUser;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;


/**
 * Writes audit events within the caller's transaction, so an event exists exactly when the change does.
 */
@ApplicationScoped
public class AuditService {

    @Inject
    AuditEventRepository auditEventRepository;

    @Inject
    CurrentUser currentUser;

    /** Records who did it: the signed-in person (null for the admin token and outside of requests). */
    public Uni<Void> record(final AuditAction action, final String entityType, final Object entityId) {
        return this.currentUser.id()
                .flatMap(userId -> this.auditEventRepository.persist(
                        AuditEvent.of(action, entityType, String.valueOf(entityId), userId)))
                .replaceWithVoid();
    }
}
