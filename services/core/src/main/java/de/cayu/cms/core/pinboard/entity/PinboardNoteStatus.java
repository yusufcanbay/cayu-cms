package de.cayu.cms.core.pinboard.entity;

/** DRAFT = only in the admin, PUBLISHED = on the website up to its last day (a change goes out with the next build — notes have no separate online copy). */
public enum PinboardNoteStatus {
    DRAFT,
    PUBLISHED
}
