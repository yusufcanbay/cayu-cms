package de.cayu.cms.core.pinboard.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import de.cayu.cms.core.common.TextRules;

/** The link of a note (table pinboard_note_link): a row only where there is one, so the column is always filled. */
@Entity
@Table(name = "pinboard_note_link")
public class PinboardNoteLink {

    @Id
    @Column(name = "note_id")
    private UUID noteId;

    @MapsId
    @OneToOne
    @JoinColumn(name = "note_id")
    private PinboardNote note;

    @Column(nullable = false, length = TextRules.URL_LENGTH)
    private String url;

    protected PinboardNoteLink() {
    }

    PinboardNoteLink(final PinboardNote note, final String url) {
        this.note = note;
        this.url = url;
    }

    public String getUrl() { return this.url; }
    void setUrl(final String url) { this.url = url; }
}
