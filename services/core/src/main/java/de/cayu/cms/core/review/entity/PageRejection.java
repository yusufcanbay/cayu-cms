package de.cayu.cms.core.review.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The last refusal of a page with its reason (table page_rejection, V8) — until it is handed in again or published. */
@Entity
@Table(name = "page_rejection")
public class PageRejection {

    /** Longest reason (column reason). */
    public static final int MAX_REASON = 500;

    @Id
    @Column(name = "page_id")
    private UUID pageId;

    @Column(name = "rejected_by", nullable = false)
    private UUID rejectedBy;

    @Column(name = "rejected_at", nullable = false)
    private Instant rejectedAt;

    @Column(name = "reason", length = MAX_REASON, nullable = false)
    private String reason;

    public static PageRejection of(final UUID pageId, final UUID rejectedBy, final Instant rejectedAt, final String reason) {
        final PageRejection rejection = new PageRejection();
        rejection.pageId = pageId;
        rejection.rejectedBy = rejectedBy;
        rejection.rejectedAt = rejectedAt;
        rejection.reason = reason;
        return rejection;
    }

    public UUID getPageId() { return this.pageId; }
    public UUID getRejectedBy() { return this.rejectedBy; }
    public Instant getRejectedAt() { return this.rejectedAt; }
    public String getReason() { return this.reason; }
}
