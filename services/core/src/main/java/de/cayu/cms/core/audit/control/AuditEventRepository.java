package de.cayu.cms.core.audit.control;

import de.cayu.cms.core.audit.entity.AuditEvent;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class AuditEventRepository implements PanacheRepositoryBase<AuditEvent, UUID> {

    /** Newest first. */
    public Uni<List<AuditEvent>> findByEntity(final String entityType, final String entityId) {
        return this.find("entityType = ?1 and entityId = ?2 order by occurredAt desc, id desc", entityType, entityId).list();
    }
}
