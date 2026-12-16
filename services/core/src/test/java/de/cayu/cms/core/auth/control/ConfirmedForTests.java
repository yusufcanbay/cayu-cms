package de.cayu.cms.core.auth.control;

import java.util.UUID;

/** A fresh confirmation for a person, as after a passkey — for tests that sign in for real and then do a confirmed action. */
public final class ConfirmedForTests {

    private ConfirmedForTests() {
    }

    /** The value of the confirmation cookie ({@link PasskeyConfirmation#COOKIE}) for this person. */
    public static String token(final PasskeyConfirmation confirmation, final UUID userId) {
        return confirmation.remember(userId);
    }
}
