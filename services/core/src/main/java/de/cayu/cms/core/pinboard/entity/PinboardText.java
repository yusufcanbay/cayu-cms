package de.cayu.cms.core.pinboard.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The texts of a note in one language view (table pinboard_note_translation) — a view has both or no row. */
@Embeddable
public class PinboardText {

    /** Lengths of the columns: a note is read in passing, longer texts belong into a page or a post. */
    public static final int MAX_TITLE = 120;
    public static final int MAX_TEXT = 300;

    @Column(nullable = false, length = MAX_TITLE)
    private String title;

    @Column(nullable = false, length = MAX_TEXT)
    private String text;

    protected PinboardText() {
    }

    public PinboardText(final String title, final String text) {
        this.title = title;
        this.text = text;
    }

    public String getTitle() { return this.title; }
    public String getText() { return this.text; }
}
