package de.cayu.cms.core.auth.boundary;

import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.AuthRequestLimiter;

/**
 * Limits the requests per sender to signing in, inviting and passkeys ({@link AuthRequestLimiter}). A Vert.x route, not a REST filter: the
 * passkey challenges under /q/webauthn/ are no REST resources. Asking whether one is signed in (status, me, check) is not counted — the
 * admin and add-on programs ask that on every page.
 */
@ApplicationScoped
public class AuthRequestFilter {

    /** Before every other route, so a refused request does no work. */
    private static final int BEFORE_ALL_ROUTES = Integer.MIN_VALUE;
    private static final String AUTH_API = "/api/auth/";
    private static final String WEBAUTHN = "/q/webauthn/";
    /** Only asking whether one is signed in: answered from the session, no work to guard. */
    private static final Set<String> NOT_COUNTED = Set.of("/api/auth/status", "/api/auth/me", "/api/auth/check");
    /** Translated by the admin; the same text as too many sign-in attempts. */
    private static final String TOO_MANY = "auth.tooManyAttempts";
    private static final int TOO_MANY_REQUESTS = 429;

    @Inject
    AuthRequestLimiter limiter;

    void register(@Observes final Router router) {
        router.route().order(BEFORE_ALL_ROUTES).handler(this::limit);
    }

    void limit(final RoutingContext context) {
        final String path = context.normalizedPath();
        final boolean counted = (path.startsWith(AUTH_API) || path.startsWith(WEBAUTHN)) && !NOT_COUNTED.contains(path);
        if (!counted) {
            context.next();
            return;
        }
        final String client = context.request().remoteAddress().host();
        if (this.limiter.allow(client)) {
            context.next();
            return;
        }
        Log.warnf("%s refused: too many requests from one sender", path);
        final String body = new JsonObject().put("code", TOO_MANY).encode();
        context.response().setStatusCode(TOO_MANY_REQUESTS).putHeader("Content-Type", "application/json").end(body);
    }
}
