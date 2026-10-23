package de.cayu.cms.core.auth.entity;

/**
 * ADMIN: everything. EDITOR: pages and media only.
 */
public enum Role {
    ADMIN,
    EDITOR;

    /** Names for {@code @RolesAllowed}. */
    public static final String ADMIN_NAME = "ADMIN";
    public static final String EDITOR_NAME = "EDITOR";
}
