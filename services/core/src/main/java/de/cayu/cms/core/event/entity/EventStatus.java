package de.cayu.cms.core.event.entity;

/** DRAFT = only in the admin, PUBLISHED = on the website (a change goes out with the next build — dates have no separate online copy). */
public enum EventStatus {
    DRAFT,
    PUBLISHED
}
