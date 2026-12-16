package de.cayu.cms.core.auth.control;

import java.time.Duration;
import java.time.Instant;

/**
 * Whether a sign-in at the provider is fresh enough to confirm an action (#33): the provider says when the person typed in their password
 * ({@code auth_time} of the ID token, OpenID Connect Core 1.0 §2). CaYu asks for a new sign-in ({@code prompt=login}); this checks the provider did.
 */
public final class OidcFreshness {

    /** Longest time between signing in at the provider and coming back — enough for typing, too short to reuse an old sign-in. */
    public static final Duration MAX_AGE = Duration.ofMinutes(5);

    private OidcFreshness() {
    }

    /** Fresh: signed in at most {@link #MAX_AGE} ago. Without a time ({@code authTime} null) never — a provider that does not say counts as not. */
    public static boolean isFresh(final Instant authTime, final Instant now) {
        if (authTime == null) {
            return false;
        }
        return !authTime.plus(MAX_AGE).isBefore(now);
    }
}
