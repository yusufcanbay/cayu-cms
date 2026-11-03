package de.cayu.cms.core.auth.control;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.logging.Log;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.CookieSameSite;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.common.ErrorDto;

/**
 * Asking for the passkey once more before rare, dangerous actions (people, roles, devices, export, mail server, AI key,
 * where form entries go). A confirmation holds for {@link #VALIDITY} in this browser only: a random token in an
 * http-only cookie, the rest stays in memory (a restart only means confirming again).
 * Only people signed in with a passkey are asked — the admin token stands for access to the server anyway.
 */
@ApplicationScoped
public class PasskeyConfirmation {

    public static final Duration VALIDITY = Duration.ofMinutes(15);
    public static final String COOKIE = "cayu-confirmed";
    public static final String REQUIRED = "auth.confirmRequired";

    private static final int TOKEN_BYTES = 32;

    private record Confirmed(UUID userId, Instant until) {
    }

    private final Map<String, Confirmed> confirmed = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    Clock clock = Clock.systemUTC();

    @Inject
    CurrentIdentityAssociation identityAssociation;

    @Inject
    CurrentVertxRequest currentRequest;

    /** The person has just confirmed with a passkey: remember it for this browser. */
    public void confirm(final UUID userId, final RoutingContext context) {
        final String token = this.remember(userId);
        final Cookie cookie = Cookie.cookie(COOKIE, token)
                .setPath("/api")
                .setHttpOnly(true)
                .setSecure("https".equals(context.request().scheme()))
                .setSameSite(CookieSameSite.STRICT)
                .setMaxAge(VALIDITY.toSeconds());
        context.response().addCookie(cookie);
        Log.infof("user %s confirmed with a passkey", userId);
    }

    /** A new token for this person, valid from now on. */
    String remember(final UUID userId) {
        this.removeExpired();
        final byte[] bytes = new byte[TOKEN_BYTES];
        this.random.nextBytes(bytes);
        final String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        final Instant until = this.clock.instant().plus(VALIDITY);
        this.confirmed.put(token, new Confirmed(userId, until));
        return token;
    }

    /** Signing out ends the confirmation too. */
    public void forget(final RoutingContext context) {
        final Cookie cookie = context.request().getCookie(COOKIE);
        if (cookie != null) {
            this.confirmed.remove(cookie.getValue());
            context.response().removeCookie(COOKIE);
        }
    }

    /** Whether this person needs no (further) confirmation in this browser. */
    public boolean isConfirmed(final SecurityIdentity identity, final String token) {
        if (identity == null || identity.isAnonymous()) {
            return false;
        }
        if (identity.getAttribute(RoleAugmentor.PASSKEY_ATTRIBUTE) == null) {
            // admin token and tests: nobody to ask
            return true;
        }
        final UUID userId = UserIds.parse(identity.getPrincipal().getName());
        final Confirmed entry = token == null ? null : this.confirmed.get(token);
        return entry != null && Objects.equals(entry.userId(), userId) && entry.until().isAfter(this.clock.instant());
    }

    /** For the current request — e.g. a service that only asks when something particular changes. */
    public Uni<Void> require() {
        final RoutingContext context = this.currentRequest.getCurrent();
        final Cookie cookie = context == null ? null : context.request().getCookie(COOKIE);
        final String token = cookie == null ? null : cookie.getValue();
        final Uni<SecurityIdentity> identity = this.identityAssociation.getDeferredIdentity();
        return identity.invoke(current -> {
            if (!this.isConfirmed(current, token)) {
                throw required();
            }
        }).replaceWithVoid();
    }

    /** 403 with the code the admin answers by asking for the passkey (and then sending the request again). */
    public static ForbiddenException required() {
        final Response response = Response.status(Response.Status.FORBIDDEN).type(MediaType.APPLICATION_JSON)
                .entity(new ErrorDto(REQUIRED)).build();
        return new ForbiddenException(response);
    }

    private void removeExpired() {
        final Instant now = this.clock.instant();
        this.confirmed.values().removeIf(entry -> !entry.until().isAfter(now));
    }
}
