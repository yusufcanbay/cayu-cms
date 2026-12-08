package de.cayu.cms.core.review.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.review.entity.PageRejection;

@ApplicationScoped
public class PageRejectionRepository implements PanacheRepositoryBase<PageRejection, UUID> {

    /** The refusal is over: handed in again or published. */
    public Uni<Long> deleteOf(final UUID pageId) {
        return this.delete("pageId = ?1", pageId);
    }
}
