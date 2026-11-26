package de.cayu.cms.core.auth.control;

import java.time.Instant;
import java.util.UUID;

import de.cayu.cms.core.common.TextRules;

/**
 * The principal name of a signed-in person: their user id, the generation of their sessions and when they signed in,
 * {@code <id>.<n>.<epoch milliseconds>}. "Sign out everywhere" counts the generation up — sessions with the old number are worthless at once
 * (RoleAugmentor); the time of signing in ends a session after its longest life, however often it was used. The WebAuthn user name is the
 * plain id.
 */
public final class UserIds {

    private static final int ID_LENGTH = 36;
    private static final char SEPARATOR = '.';

    private UserIds() {
    }

    /** Principal name for a session of this person, started at {@code signedIn}. */
    public static String principal(final UUID id, final int generation, final Instant signedIn) {
        return id + String.valueOf(SEPARATOR) + generation + SEPARATOR + signedIn.toEpochMilli();
    }

    /** User id from a principal / WebAuthn user name, or null (e.g. admin token, tests). */
    public static UUID parse(final String name) {
        if (name == null || name.length() < ID_LENGTH) {
            return null;
        }
        if (name.length() > ID_LENGTH && name.charAt(ID_LENGTH) != SEPARATOR) {
            return null;
        }
        // not a person's id (another kind of principal): no person
        return TextRules.uuidOrNull(name.substring(0, ID_LENGTH));
    }

    /** Session generation from a principal name; -1 when there is none (a plain id is no session). */
    public static int generation(final String name) {
        final String[] parts = sessionParts(name);
        if (parts.length == 0) {
            return -1;
        }
        try {
            return Integer.parseInt(parts[0]);
        } catch (final NumberFormatException _) {
            // no number after the separator: no session generation, like a plain id
            return -1;
        }
    }

    /** When the session started; null when the name has none (a plain id, a session from before signing-in times were kept). */
    public static Instant signedIn(final String name) {
        final String[] parts = sessionParts(name);
        // generation and time of signing in
        final int withTime = 2;
        if (parts.length != withTime) {
            return null;
        }
        try {
            return Instant.ofEpochMilli(Long.parseLong(parts[1]));
        } catch (final NumberFormatException _) {
            // no number: no time, so no valid session
            return null;
        }
    }

    /** What follows the id of a person's principal, split at the separator; empty when it is none. */
    private static String[] sessionParts(final String name) {
        if (parse(name) == null || name.length() <= ID_LENGTH + 1) {
            return new String[0];
        }
        final String rest = name.substring(ID_LENGTH + 1);
        final int separator = rest.indexOf(SEPARATOR);
        if (separator < 0) {
            return new String[]{rest};
        }
        if (rest.indexOf(SEPARATOR, separator + 1) >= 0) {
            // more parts than a session has: none
            return new String[0];
        }
        return new String[]{rest.substring(0, separator), rest.substring(separator + 1)};
    }
}
