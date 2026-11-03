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

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Snapshot of a page draft, taken on create, save, publish and restore; deleted together with its page. Only a
 * SAVED revision is updated: by further saves of the same person shortly after (see {@link #takesSaveOf}).
 * {@code translations} = {@code {"de": {"slug", "title", "description"}, ...}}.
 */
@Entity
@Table(name = "page_revision")
public class PageRevision {

    /** The fields of a translation in {@code translations} — written here, read by PageService. */
    public static final String SLUG = "slug";
    public static final String TITLE = "title";
    public static final String DESCRIPTION = "description";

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

    /** Time of the state held — the last save that went into this revision. */
    @Column(name = "date_modified", nullable = false)
    private Instant dateModified;

    public static PageRevision of(final Page page, final RevisionReason reason, final UUID userId) {
        final PageRevision revision = new PageRevision();
        revision.page = page;
        revision.reason = reason;
        revision.translations = translationsToJson(page.getTranslations());
        revision.content = page.getContent().deepCopy();
        revision.userId = userId;
        return revision;
    }

    /** True if a save of this person still belongs to this revision: a SAVED one, started less than session ago. */
    public boolean takesSaveOf(final UUID user, final Instant now, final Duration session) {
        return this.reason == RevisionReason.SAVED && Objects.equals(this.userId, user)
                && this.dateCreated.isAfter(now.minus(session));
    }

    /** Takes the current state of the page (a further save in the same session). */
    public void replaceWith(final Page page) {
        this.translations = translationsToJson(page.getTranslations());
        this.content = page.getContent().deepCopy();
        this.dateModified = Instant.now();
    }

    private static JsonNode translationsToJson(final Map<String, PageTranslation> translations) {
        final ObjectNode json = JsonNodeFactory.instance.objectNode();
        new TreeMap<>(translations).forEach((language, translation) -> json.putObject(language)
                .put(SLUG, translation.getSlug())
                .put(TITLE, translation.getTitle())
                .put(DESCRIPTION, translation.getDescription()));
        return json;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UuidCreator.getTimeOrderedEpoch();
        }
        this.dateCreated = Instant.now();
        this.dateModified = this.dateCreated;
    }

    public UUID getId() { return this.id; }
    public Page getPage() { return this.page; }
    public RevisionReason getReason() { return this.reason; }
    public JsonNode getTranslations() { return this.translations; }
    public JsonNode getContent() { return this.content; }
    public UUID getUserId() { return this.userId; }
    public Instant getDateCreated() { return this.dateCreated; }
    public Instant getDateModified() { return this.dateModified; }
}
