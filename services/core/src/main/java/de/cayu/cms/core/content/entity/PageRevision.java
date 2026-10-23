package de.cayu.cms.core.content.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable snapshot of a page, taken on save, publish and restore. Never updated, only deleted together
 * with its page.
 */
@Entity
@Table(name = "page_revision")
public class PageRevision {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "page_id", nullable = false)
    private Page page;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private RevisionReason reason;

    @Column(nullable = false)
    private String title;

    @Column(length = 500)
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode content;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    /**
     * Creates a snapshot of the current draft of the given page.
     */
    public static PageRevision of(final Page page, final RevisionReason reason, final UUID userId) {
        final PageRevision revision = new PageRevision();
        revision.page = page;
        revision.reason = reason;
        revision.title = page.getTitle();
        revision.description = page.getDescription();
        revision.content = page.getContent().deepCopy();
        revision.userId = userId;
        return revision;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UuidCreator.getTimeOrderedEpoch();
        }
        this.dateCreated = Instant.now();
    }

    public UUID getId() { return this.id; }
    public Page getPage() { return this.page; }
    public RevisionReason getReason() { return this.reason; }
    public String getTitle() { return this.title; }
    public String getDescription() { return this.description; }
    public JsonNode getContent() { return this.content; }
    public UUID getUserId() { return this.userId; }
    public Instant getDateCreated() { return this.dateCreated; }
}
