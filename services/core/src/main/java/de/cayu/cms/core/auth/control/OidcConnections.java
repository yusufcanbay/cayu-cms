package de.cayu.cms.core.auth.control;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;

import io.vertx.core.http.Cookie;
import io.vertx.core.http.CookieSameSite;
import io.vertx.ext.web.RoutingContext;

/**
 * Who wants to connect with the login of the provider (#33), while the browser is away signing in there: the person of an invitation or a signed-in
 * person. Kept here, not in the browser — the cookie carries only a random name for it, so nobody can claim someone else on the way back. Only in
 * memory: a restart in between means signing in once more.
 */
@ApplicationScoped
public class OidcConnections {

    /** As long as signing in at the provider may take; the cookie lives as long. */
    static final Duration VALIDITY = Duration.ofMinutes(5);
    /** Waiting connections at most — bounds the memory; the oldest go first, they end soon anyway. */
    static final int MAX_WAITING = 10_000;
    static final String COOKIE = "cayu-oidc-connect";
    /** Only the paths of signing in over OIDC see the cookie. */
    private static final String COOKIE_PATH = "/api/auth/oidc";
    private static final int NAME_BYTES = 32;
    private static final String HTTPS = "https";

    /** What the browser comes back for. */
    public enum Kind {
        /** The person of an invitation connects ({@code inviteToken}). */
        INVITE,
        /** A signed-in person connects ({@code userId}). */
        CONNECT,
        /** A signed-in person confirms by signing in at the provider again ({@code userId}). */
        CONFIRM
    }

    /** One of the two is null: the token for {@link Kind#INVITE}, the person otherwise. */
    public record Waiting(Kind kind, String inviteToken, UUID userId, Instant until) {
    }

    private final Map<String, Waiting> waiting = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    Clock clock = Clock.systemUTC();

    /** The person of this invitation connects on the way back. */
    public void forInvite(final String token, final RoutingContext context) {
        this.remember(new Waiting(Kind.INVITE, token, null, this.clock.instant().plus(VALIDITY)), context);
    }

    /** This signed-in person connects on the way back. */
    public void forUser(final UUID userId, final RoutingContext context) {
        this.remember(new Waiting(Kind.CONNECT, null, userId, this.clock.instant().plus(VALIDITY)), context);
    }

    /** This signed-in person confirms on the way back. */
    public void forConfirmation(final UUID userId, final RoutingContext context) {
        this.remember(new Waiting(Kind.CONFIRM, null, userId, this.clock.instant().plus(VALIDITY)), context);
    }

    /** The connection this browser waits for, if any and not expired — taken: it counts once, and the cookie goes. */
    public Optional<Waiting> take(final RoutingContext context) {
        final Cookie cookie = context.request().getCookie(COOKIE);
        if (cookie == null) {
            return Optional.empty();
        }
        // the name first: removing the cookie empties the object too
        final String name = cookie.getValue();
        context.response().removeCookie(COOKIE);
        final Waiting found = this.waiting.remove(name);
        if (found == null || !this.clock.instant().isBefore(found.until())) {
            return Optional.empty();
        }
        return Optional.of(found);
    }

    private void remember(final Waiting entry, final RoutingContext context) {
        final Instant now = this.clock.instant();
        this.waiting.values().removeIf(old -> !now.isBefore(old.until()));
        if (this.waiting.size() >= MAX_WAITING) {
            this.waiting.entrySet().stream().min(Map.Entry.comparingByValue((first, second) -> first.until().compareTo(second.until())))
                    .map(Map.Entry::getKey).ifPresent(this.waiting::remove);
        }
        final byte[] bytes = new byte[NAME_BYTES];
        this.random.nextBytes(bytes);
        final String name = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        this.waiting.put(name, entry);
        // Lax, not Strict: the provider sends the browser back from its own site, and the cookie must come along
        final Cookie cookie = Cookie.cookie(COOKIE, name)
                .setPath(COOKIE_PATH)
                .setHttpOnly(true)
                .setSecure(HTTPS.equals(context.request().scheme()))
                .setSameSite(CookieSameSite.LAX)
                .setMaxAge(VALIDITY.toSeconds());
        context.response().addCookie(cookie);
    }
}
