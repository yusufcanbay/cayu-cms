package de.cayu.cms.core.content.entity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Immutable snapshot of a page draft, taken on save, publish and restore. Never updated, only deleted together
 * with its page. {@code translations} = {@code {"de": {"slug", "title", "description"}, ...}}.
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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode translations;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode content;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "date_created", nullable = false)
    private Instant dateCreated;

    public static PageRevision of(final Page page, final RevisionReason reason, final UUID userId) {
        final PageRevision revision = new PageRevision();
        revision.page = page;
        revision.reason = reason;
        revision.translations = translationsToJson(page.getTranslations());
        revision.content = page.getContent().deepCopy();
        revision.userId = userId;
        return revision;
    }

    private static JsonNode translationsToJson(final Map<String, PageTranslation> translations) {
        final ObjectNode json = JsonNodeFactory.instance.objectNode();
        new TreeMap<>(translations).forEach((language, translation) -> json.putObject(language)
                .put("slug", translation.getSlug())
                .put("title", translation.getTitle())
                .put("description", translation.getDescription()));
        return json;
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
    public JsonNode getTranslations() { return this.translations; }
    public JsonNode getContent() { return this.content; }
    public UUID getUserId() { return this.userId; }
    public Instant getDateCreated() { return this.dateCreated; }
}
