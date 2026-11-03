package de.cayu.cms.core.content.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * A page or blog post. The structure ({@code content} = {@code {"blocks": [...]}}) exists once; texts per
 * language view live in {@code translations} and inside the blocks. Draft fields are edited, the
 * {@code published*} fields are what the generator renders into the public site.
 */
@Entity
@Table(name = "page")
public class Page extends UuidEntity {

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private PageType type;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private PageStatus status;

    /** Key = language view, e.g. {@code "de"}, {@code "en"}, {@code "de-x-easy"}. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "page_translation", joinColumns = @JoinColumn(name = "page_id"))
    @MapKeyColumn(name = "language", length = 20)
    private Map<String, PageTranslation> translations = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode content;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "published_content", columnDefinition = "jsonb")
    private JsonNode publishedContent;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** Posts only: date shown on the website — set on first publishing, re-publishing keeps it. */
    @Column(name = "post_date")
    private LocalDate postDate;

    /** True if the page is published but the draft differs from what the public site shows. */
    public boolean hasUnpublishedChanges() {
        return this.status == PageStatus.PUBLISHED
                && (!Objects.equals(this.content, this.publishedContent)
                || this.translations.values().stream().anyMatch(PageTranslation::hasUnpublishedChanges));
    }

    public PageType getType() { return this.type; }
    public void setType(final PageType type) { this.type = type; }
    public PageStatus getStatus() { return this.status; }
    public void setStatus(final PageStatus status) { this.status = status; }
    public Map<String, PageTranslation> getTranslations() { return this.translations; }
    public JsonNode getContent() { return this.content; }
    public void setContent(final JsonNode content) { this.content = content; }
    public JsonNode getPublishedContent() { return this.publishedContent; }
    public void setPublishedContent(final JsonNode publishedContent) { this.publishedContent = publishedContent; }
    public Instant getPublishedAt() { return this.publishedAt; }
    public void setPublishedAt(final Instant publishedAt) { this.publishedAt = publishedAt; }
    public LocalDate getPostDate() { return this.postDate; }
    public void setPostDate(final LocalDate postDate) { this.postDate = postDate; }
}
