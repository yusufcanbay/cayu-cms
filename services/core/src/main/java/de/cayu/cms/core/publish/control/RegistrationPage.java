package de.cayu.cms.core.publish.control;

import java.util.Locale;

/**
 * The pages of the registration for dates (ticket #31) beside the page of each date, written by the generator per view: where the visitor lands
 * after sending, after a click in a mail, after confirming or signing off. {@link #CONFIRM} and {@link #CANCEL} hold a button with the secret of the
 * link — the server fills it in ({@link #TOKEN}), so a mail program that opens links by itself changes nothing.
 */
public enum RegistrationPage {
    /** Sent: please confirm in the mail. */
    SENT,
    /** Not taken: the form was not filled in as it should be, or the mail could not be sent. */
    FAILED,
    /** No more room on a chosen day. */
    FULL,
    /** Not open (any more): past the last day, or the date is gone. */
    CLOSED,
    /** The button to confirm (from the first mail). */
    CONFIRM,
    /** The button to sign off (from the second mail). */
    CANCEL,
    /** Confirmed: the places are taken. */
    CONFIRMED,
    /** Confirmed while all places are taken: on the waiting list (ticket #42) — its place is in the mail (this page is a file, the same for all). */
    WAITING,
    /** Signed off: the places are free again. */
    CANCELLED,
    /** The link is not valid (any more): confirmed too late, signed off already. */
    INVALID;

    /** Stands in the pages {@link #CONFIRM} and {@link #CANCEL} where the server puts the secret of the link (URL-safe, nothing to escape). */
    public static final String TOKEN = "__CAYU_TOKEN__";

    /** Its part of the address: {@code sent}, {@code confirm} … */
    public String segment() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
