package de.cayu.cms.core.auth.control;

/** A change among the admins that the warning address hears of (AdminChangeMail): who, and what happened. */
public record AdminChange(Kind kind, String name) {

    public enum Kind {
        /** Invited as admin, or an editor made admin. */
        BECAME_ADMIN,
        /** An admin made editor. */
        NO_LONGER_ADMIN,
        /** An admin deleted. */
        REMOVED,
        /** A new invitation (another device) for an admin — also the emergency link from the server. */
        NEW_DEVICE,
        /** Someone else is the owner now. */
        OWNER
    }
}
