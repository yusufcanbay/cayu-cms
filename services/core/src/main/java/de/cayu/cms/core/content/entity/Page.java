package de.cayu.cms.core.content.entity;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.UuidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Objects;

/**
 * A page or blog post. Title, description and {@code content} are the draft being edited, the
 * {@code published*} fields the state the generator renders into the public site. Content is an object
 * of the form {@code {"blocks": [...]}}.
 */
@Entity
@Table(name = "page")
public class Page extends UuidEntity {

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private PageType type;

    @Column(length = 200, nullable = false)
    private String slug;

    /** BCP-47 language code used as {@code lang} attribute, e.g. {@code "de"}. */
    @Column(length = 10, nullable = false)
    private String language = "de";

    @Column(nullable = false)
    private String title;

    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private PageStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode content;

    @Column(name = "published_title")
    private String publishedTitle;

    @Column(name = "published_description", length = 500)
    private String publishedDescription;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "published_content", columnDefinition = "jsonb")
    private JsonNode publishedContent;

    @Column(name = "published_at")
    private Instant publishedAt;

    public PageType getType() { return this.type; }
    public void setType(final PageType type) { this.type = type; }
    public String getSlug() { return this.slug; }
    public void setSlug(final String slug) { this.slug = slug; }
    public String getLanguage() { return this.language; }
    public void setLanguage(final String language) { this.language = language; }
    public String getTitle() { return this.title; }
    public void setTitle(final String title) { this.title = title; }
    public String getDescription() { return this.description; }
    public void setDescription(final String description) { this.description = description; }
    public PageStatus getStatus() { return this.status; }
    public void setStatus(final PageStatus status) { this.status = status; }
    public JsonNode getContent() { return this.content; }
    public void setContent(final JsonNode content) { this.content = content; }
    public String getPublishedTitle() { return this.publishedTitle; }
    public void setPublishedTitle(final String publishedTitle) { this.publishedTitle = publishedTitle; }
    public String getPublishedDescription() { return this.publishedDescription; }
    public void setPublishedDescription(final String publishedDescription) { this.publishedDescription = publishedDescription; }
    public JsonNode getPublishedContent() { return this.publishedContent; }
    public void setPublishedContent(final JsonNode publishedContent) { this.publishedContent = publishedContent; }
    public Instant getPublishedAt() { return this.publishedAt; }
    public void setPublishedAt(final Instant publishedAt) { this.publishedAt = publishedAt; }

    /** True if the page is published but the draft differs from what the public site shows. */
    public boolean hasUnpublishedChanges() {
        return this.status == PageStatus.PUBLISHED
                && (!Objects.equals(this.title, this.publishedTitle)
                || !Objects.equals(this.description, this.publishedDescription)
                || !Objects.equals(this.content, this.publishedContent));
    }
}
