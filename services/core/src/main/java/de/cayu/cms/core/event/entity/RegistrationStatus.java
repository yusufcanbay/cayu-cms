package de.cayu.cms.core.event.entity;

/** A registration for a date (ticket #31): waits for the click in the mail, then takes its places — or, all taken, waits for one (ticket #42). */
public enum RegistrationStatus {
    PENDING,
    CONFIRMED,
    /** Confirmed while all places were taken: on the waiting list, moves up when a place becomes free — in the order of {@code date_created}. */
    WAITING
}
