package de.cayu.cms.core.review.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A page waiting for review (table page_review, V8): one row while it waits. */
@Entity
@Table(name = "page_review")
public class PageReview {

    @Id
    @Column(name = "page_id")
    private UUID pageId;

    @Column(name = "submitted_by", nullable = false)
    private UUID submittedBy;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    public static PageReview of(final UUID pageId, final UUID submittedBy, final Instant submittedAt) {
        final PageReview review = new PageReview();
        review.pageId = pageId;
        review.submittedBy = submittedBy;
        review.submittedAt = submittedAt;
        return review;
    }

    public UUID getPageId() { return this.pageId; }
    public UUID getSubmittedBy() { return this.submittedBy; }
    public Instant getSubmittedAt() { return this.submittedAt; }
}
