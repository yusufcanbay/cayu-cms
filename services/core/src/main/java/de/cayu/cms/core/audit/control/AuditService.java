package de.cayu.cms.core.audit.control;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.boundary.AuditEventDto;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.audit.entity.AuditEvent;
import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.CurrentUser;

/**
 * Writes audit events within the caller's transaction, so an event exists exactly when the change does; reads the
 * log for the admin.
 */
@ApplicationScoped
public class AuditService {

    @Inject
    AuditEventRepository auditEventRepository;

    @Inject
    CurrentUser currentUser;

    @Inject
    AppUserRepository appUserRepository;

    /** Records who did it: the signed-in person (null for the admin token and outside of requests). */
    public Uni<Void> record(final AuditAction action, final AuditEntity entityType, final Object entityId) {
        return this.record(action, entityType, entityId, null);
    }

    /**
     * Same, with a readable name of the entity at the time (shown in the log, also after deleting). In the caller's
     * transaction, or in its own (e.g. after files were written).
     */
    @WithTransaction
    public Uni<Void> record(final AuditAction action, final AuditEntity entityType, final Object entityId, final String label) {
        return this.currentUser.id()
                .flatMap(userId -> this.auditEventRepository.persist(
                        AuditEvent.of(action, entityType, String.valueOf(entityId), label, userId)))
                .replaceWithVoid();
    }

    /** Newest first, with the names of the people (as they are called now). */
    /** One page of the log with the names of the people. */
    @WithSession
    public Uni<List<AuditEventDto>> findPage(final AuditQuery query, final int page, final int size) {
        final Uni<List<AuditEvent>> events = this.auditEventRepository.findPage(query, page, size);
        return events.flatMap(this::withNames);
    }

    /** How many entries match in all — asked on its own, as it takes longer than a page in a long log. */
    @WithSession
    public Uni<Long> count(final AuditQuery query) {
        return this.auditEventRepository.countMatching(query);
    }

    private Uni<List<AuditEventDto>> withNames(final List<AuditEvent> events) {
        final Set<UUID> ids = events.stream().map(AuditEvent::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        final Uni<Map<UUID, String>> names = this.appUserRepository.namesById(ids);
        return names.map(byId -> events.stream().map(event -> new AuditEventDto(event.getId(), event.getAction(),
                event.getEntityType(), event.getEntityId(), event.getLabel(), event.getUserId(),
                event.getUserId() == null ? null : byId.get(event.getUserId()), event.getOccurredAt())).toList());
    }
}
