package de.cayu.cms.core.review.control;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.review.entity.PageReview;

@ApplicationScoped
public class PageReviewRepository implements PanacheRepositoryBase<PageReview, UUID> {

    /** The page no longer waits (published or refused). */
    public Uni<Long> deleteOf(final UUID pageId) {
        return this.delete("pageId = ?1", pageId);
    }
}
