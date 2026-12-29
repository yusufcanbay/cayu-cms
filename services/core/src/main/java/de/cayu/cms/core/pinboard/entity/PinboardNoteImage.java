package de.cayu.cms.core.pinboard.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** The picture of a note (table pinboard_note_image): a row only where there is one, so the column is always filled. */
@Entity
@Table(name = "pinboard_note_image")
public class PinboardNoteImage {

    @Id
    @Column(name = "note_id")
    private UUID noteId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "note_id")
    private PinboardNote note;

    @Column(name = "media_id", nullable = false)
    private UUID mediaId;

    protected PinboardNoteImage() {
    }

    PinboardNoteImage(final PinboardNote note, final UUID mediaId) {
        this.note = note;
        this.mediaId = mediaId;
    }

    public UUID getMediaId() { return this.mediaId; }
    void setMediaId(final UUID mediaId) { this.mediaId = mediaId; }
}
