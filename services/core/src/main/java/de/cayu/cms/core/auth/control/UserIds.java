package de.cayu.cms.core.auth.control;

import java.util.UUID;

/**
 * The principal name of a signed-in person is their user id.
 */
public final class UserIds {

    private UserIds() {
    }

    /** User id from a principal / WebAuthn user name, or null (e.g. admin token, tests). */
    public static UUID parse(final String name) {
        if (name == null || name.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(name);
        } catch (final IllegalArgumentException _) {
            return null;
        }
    }
}
