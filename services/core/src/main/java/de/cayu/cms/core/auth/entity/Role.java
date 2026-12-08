package de.cayu.cms.core.auth.entity;

import java.util.Set;

/**
 * Fixed by CaYu (table role, V6) — a person has ADMIN or EDITOR (the main role), the owner OWNER as well.
 * ADMIN: everything. EDITOR: pages and media only. OWNER: the one who set CaYu up — other admins cannot remove them, take ADMIN away or
 * remove their devices; only they hand it over (or a command on the server).
 */
public enum Role {
    ADMIN,
    EDITOR,
    OWNER,
    /** Besides EDITOR: may publish what others handed in for review (ticket #8, V8) — admins may anyway. */
    REVIEWER;

    /** Names for {@code @RolesAllowed}. */
    public static final String ADMIN_NAME = "ADMIN";
    public static final String EDITOR_NAME = "EDITOR";
    public static final String REVIEWER_NAME = "REVIEWER";

    /** The roles one chooses for a person — OWNER is not chosen, it is handed over. */
    public static final Set<Role> MAIN = Set.of(ADMIN, EDITOR);
}
