package de.cayu.cms.core.pinboard.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * A note of the pinboard (ticket #55): short texts per language view and the last day it is on the website. Picture and link lie in tables of their own,
 * a row only where the note has one (orphan removal) — so no column is empty.
 */
@Entity
@Table(name = "pinboard_note")
public class PinboardNote extends UuidEntity {

    /** The side that owns the optional rows. */
    private static final String OWNER = "note";

    @Column(name = "visible_until", nullable = false)
    private LocalDate visibleUntil;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private PinboardNoteStatus status;

    @Column(name = "posted_at", nullable = false)
    private Instant postedAt;

    @ElementCollection
    @CollectionTable(name = "pinboard_note_translation", joinColumns = @JoinColumn(name = "note_id"))
    @MapKeyColumn(name = "language", length = 20)
    private Map<String, PinboardText> texts = new HashMap<>();

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private PinboardNoteImage image;

    @OneToOne(mappedBy = OWNER, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private PinboardNoteLink link;

    /** The last day on the website — that day included. */
    public LocalDate getVisibleUntil() { return this.visibleUntil; }
    public void setVisibleUntil(final LocalDate visibleUntil) { this.visibleUntil = visibleUntil; }
    public PinboardNoteStatus getStatus() { return this.status; }
    public void setStatus(final PinboardNoteStatus status) { this.status = status; }
    /** When it was put up — again, when it was over or a draft: the newest shows first. */
    public Instant getPostedAt() { return this.postedAt; }
    public void setPostedAt(final Instant postedAt) { this.postedAt = postedAt; }
    public Map<String, PinboardText> getTexts() { return this.texts; }

    /** The medium of its picture — null without one. */
    public UUID getImageId() {
        if (this.image == null) {
            return null;
        }
        return this.image.getMediaId();
    }

    public void setImageId(final UUID mediaId) {
        if (mediaId == null) {
            this.image = null;
        } else if (this.image == null) {
            this.image = new PinboardNoteImage(this, mediaId);
        } else {
            this.image.setMediaId(mediaId);
        }
    }

    /** Where it leads — null without a link. */
    public String getLinkUrl() {
        if (this.link == null) {
            return null;
        }
        return this.link.getUrl();
    }

    public void setLinkUrl(final String url) {
        if (url == null) {
            this.link = null;
        } else if (this.link == null) {
            this.link = new PinboardNoteLink(this, url);
        } else {
            this.link.setUrl(url);
        }
    }

    public boolean isPublished() { return this.status == PinboardNoteStatus.PUBLISHED; }
}
