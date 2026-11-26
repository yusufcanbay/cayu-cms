package de.cayu.cms.core.content.entity;

import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Texts of a page in one language view. {@code slug} is set for languages only — the easy-language variant
 * uses the slug of its language.
 */
@Embeddable
public class PageTranslation {

    @Column(length = 200)
    private String slug;

    @Column(nullable = false)
    private String title;

    @Column(length = 500)
    private String description;

    @Column(name = "published_title")
    private String publishedTitle;

    @Column(name = "published_description", length = 500)
    private String publishedDescription;

    public PageTranslation() {
    }

    public PageTranslation(final String slug, final String title, final String description) {
        this.slug = slug;
        this.title = title;
        this.description = description;
    }

    public boolean isPublished() {
        return this.publishedTitle != null;
    }

    public boolean hasUnpublishedChanges() {
        return !Objects.equals(this.title, this.publishedTitle) || !Objects.equals(this.description, this.publishedDescription);
    }

    public void publish() {
        this.publishedTitle = this.title;
        this.publishedDescription = this.description;
    }

    /** The title and description typed since publishing are dropped: again those online. */
    public void discard() {
        this.title = this.publishedTitle;
        this.description = this.publishedDescription;
    }

    /** What is online, as an export says (an import): may differ from the draft. */
    public void restorePublished(final String title, final String description) {
        this.publishedTitle = title;
        this.publishedDescription = description;
    }

    public void unpublish() {
        this.publishedTitle = null;
        this.publishedDescription = null;
    }

    public String getSlug() { return this.slug; }
    public void setSlug(final String slug) { this.slug = slug; }
    public String getTitle() { return this.title; }
    public void setTitle(final String title) { this.title = title; }
    public String getDescription() { return this.description; }
    public void setDescription(final String description) { this.description = description; }
    public String getPublishedTitle() { return this.publishedTitle; }
    public String getPublishedDescription() { return this.publishedDescription; }
}
