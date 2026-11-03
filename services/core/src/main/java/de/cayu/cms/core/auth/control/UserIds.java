package de.cayu.cms.core.auth.control;

import java.util.UUID;

/**
 * The principal name of a signed-in person: their user id and the generation of their sessions, {@code <id>.<n>}.
 * "Sign out everywhere" counts the generation up — sessions with the old number are worthless at once (RoleAugmentor).
 * The WebAuthn user name is the plain id.
 */
public final class UserIds {

    private static final int ID_LENGTH = 36;
    private static final char SEPARATOR = '.';

    private UserIds() {
    }

    /** Principal name for a session of this person. */
    public static String principal(final UUID id, final int generation) {
        return id + String.valueOf(SEPARATOR) + generation;
    }

    /** User id from a principal / WebAuthn user name, or null (e.g. admin token, tests). */
    public static UUID parse(final String name) {
        if (name == null || name.length() < ID_LENGTH) {
            return null;
        }
        if (name.length() > ID_LENGTH && name.charAt(ID_LENGTH) != SEPARATOR) {
            return null;
        }
        try {
            return UUID.fromString(name.substring(0, ID_LENGTH));
        } catch (final IllegalArgumentException _) {
            // not a person's id (another kind of principal): no person
            return null;
        }
    }

    /** Session generation from a principal name; -1 when there is none (a plain id is no session). */
    public static int generation(final String name) {
        if (parse(name) == null || name.length() <= ID_LENGTH + 1) {
            return -1;
        }
        try {
            return Integer.parseInt(name.substring(ID_LENGTH + 1));
        } catch (final NumberFormatException _) {
            // no number after the separator: no session generation, like a plain id
            return -1;
        }
    }
}
