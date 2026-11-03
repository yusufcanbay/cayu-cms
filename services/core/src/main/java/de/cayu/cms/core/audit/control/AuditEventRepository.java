package de.cayu.cms.core.audit.control;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.audit.entity.AuditEvent;

@ApplicationScoped
public class AuditEventRepository implements PanacheRepositoryBase<AuditEvent, UUID> {

    /** Newest first. */
    public Uni<List<AuditEvent>> findByEntity(final AuditEntity entityType, final String entityId) {
        return this.find("entityType = ?1 and entityId = ?2 order by occurredAt desc, id desc", entityType, entityId).list();
    }

    /** Newest first, at most {@code limit}; {@code before} = id of the last one already shown (ids are time-ordered). */
    public Uni<List<AuditEvent>> findRecent(final UUID before, final int limit) {
        return (before == null
                ? this.find("order by id desc")
                : this.find("id < ?1 order by id desc", before))
                .page(0, limit).list();
    }

    /** Deletes entries from before {@code cutoff}; returns how many. */
    public Uni<Long> deleteOlderThan(final Instant cutoff) {
        return this.delete("occurredAt < ?1", cutoff);
    }
}
