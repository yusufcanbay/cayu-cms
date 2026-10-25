package de.cayu.cms.core.audit.control;

import de.cayu.cms.core.audit.boundary.AuditEventDto;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEvent;
import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.CurrentUser;
import de.cayu.cms.core.auth.entity.AppUser;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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
    public Uni<Void> record(final AuditAction action, final String entityType, final Object entityId) {
        return this.record(action, entityType, entityId, null);
    }

    /** Same, with a readable name of the entity at the time (shown in the log, also after deleting). */
    public Uni<Void> record(final AuditAction action, final String entityType, final Object entityId, final String label) {
        return this.currentUser.id()
                .flatMap(userId -> this.auditEventRepository.persist(
                        AuditEvent.of(action, entityType, String.valueOf(entityId), label, userId)))
                .replaceWithVoid();
    }

    /** Newest first, with the names of the people (as they are called now). */
    @WithSession
    public Uni<List<AuditEventDto>> findRecent(final UUID before, final int limit) {
        return this.auditEventRepository.findRecent(before, limit)
                .flatMap(events -> {
                    final Set<UUID> ids = events.stream().map(AuditEvent::getUserId).filter(Objects::nonNull)
                            .collect(Collectors.toSet());
                    final Uni<Map<UUID, String>> names = ids.isEmpty() ? Uni.createFrom().item(Map.of())
                            : this.appUserRepository.list("id in ?1", ids)
                                    .map(users -> users.stream().collect(Collectors.toMap(AppUser::getId, AppUser::getName)));
                    return names.map(byId -> events.stream().map(event -> new AuditEventDto(event.getId(), event.getAction(),
                            event.getEntityType(), event.getEntityId(), event.getLabel(), event.getUserId(),
                            event.getUserId() == null ? null : byId.get(event.getUserId()), event.getOccurredAt())).toList());
                });
    }
}
