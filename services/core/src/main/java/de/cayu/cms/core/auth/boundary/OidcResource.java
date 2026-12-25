package de.cayu.cms.core.auth.boundary;

import java.time.Instant;
import java.util.Optional;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.json.JsonNumber;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;
import io.quarkus.logging.Log;
import io.quarkus.oidc.IdToken;
import io.quarkus.oidc.OidcSession;
import io.quarkus.security.Authenticated;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.OidcConnections;
import de.cayu.cms.core.auth.control.OidcFreshness;
import de.cayu.cms.core.auth.control.OidcLoginService;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.control.PasskeyConfirmation;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.SetupCode;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.update.control.UpdateLock;

/**
 * Signing in over OIDC (#33). {@code login} and {@code callback} are guarded by quarkus-oidc's code flow (application.properties): {@code login}
 * sends the browser to the provider, which sends it back to {@code callback}. There the ID token says who signed in; a connected person — or the one
 * waiting to connect ({@link OidcConnections}) — gets CaYu's own session and the session of quarkus-oidc is dropped at once: never two kinds of
 * session side by side. {@code connect} starts connecting the person of an invitation.
 */
@Path("/api/auth/oidc")
public class OidcResource {

    /** After signing in: the admin. */
    static final String ADMIN = "/admin/";
    /** Not connected or refused — the same answer whatever the reason, as for every failed sign-in. */
    static final String FAILED = "/admin/?signIn=failed";
    /** Where the browser goes to the provider. */
    static final String LOGIN = "/api/auth/oidc/login";
    /** Where the browser goes to the provider to confirm. */
    static final String CONFIRM = "/api/auth/oidc/confirm";
    /** After confirming: the admin, which repeats what waited for it. */
    static final String CONFIRMED = "/admin/?confirmed=oidc";
    static final String NOT_CONFIRMED = "/admin/?confirmed=failed";
    /** When the person signed in at the provider (OpenID Connect Core 1.0 §2). */
    private static final String AUTH_TIME = "auth_time";

    @Inject
    @IdToken
    JsonWebToken idToken;

    @Inject
    OidcSession oidcSession;

    @Inject
    OidcLoginService oidcLoginService;

    @Inject
    OidcSettingsService oidcSettingsService;

    @Inject
    OidcConnections oidcConnections;

    @Inject
    SessionService sessionService;

    @Inject
    SetupCode setupCode;

    @Inject
    PasskeyConfirmation passkeyConfirmation;

    @Inject
    UpdateLock updateLock;

    /** Only reached with a session of quarkus-oidc already there (e.g. a second tab): handled like coming back. */
    @GET
    @Path("/login")
    @Authenticated
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> login(final RoutingContext context) {
        return this.callback(context);
    }

    @GET
    @Path("/callback")
    @Authenticated
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> callback(final RoutingContext context) {
        final String issuer = this.idToken.getIssuer();
        final String subject = this.idToken.getSubject();
        final Optional<OidcConnections.Waiting> waiting = this.oidcConnections.take(context);
        final Uni<AppUser> person = this.person(waiting, issuer, subject);
        return person
                .onFailure().recoverWithItem(failure -> {
                    Log.infof("oidc sign-in refused: %s", failure.getMessage());
                    return null;
                })
                .call(_ -> this.oidcSession.logout())
                .map(found -> {
                    if (found == null) {
                        return onwards(FAILED);
                    }
                    if (found.isAdmin()) {
                        this.setupCode.close();
                    }
                    this.sessionService.keep(found.getId(), found.getSessionGeneration(), context);
                    return onwards(ADMIN);
                });
    }

    /**
     * Back from signing in at the provider again (its own tenant asks with {@code prompt=login}, OidcTenantResolver): if the login is the waiting
     * person's and fresh ({@link OidcFreshness}), the browser counts as confirmed — as after a passkey.
     */
    @GET
    @Path("/confirm")
    @Authenticated
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> confirm(final RoutingContext context) {
        final Optional<OidcConnections.Waiting> waiting = this.oidcConnections.take(context)
                .filter(found -> found.kind() == OidcConnections.Kind.CONFIRM);
        final Instant authTime = authTime(this.idToken.getClaim(AUTH_TIME));
        final boolean fresh = OidcFreshness.isFresh(authTime, Instant.now());
        final Uni<AppUser> person = this.oidcLoginService.person(this.idToken.getIssuer(), this.idToken.getSubject());
        return person
                .call(_ -> this.oidcSession.logout())
                .map(found -> {
                    if (found == null || waiting.isEmpty() || !found.getId().equals(waiting.get().userId()) || !fresh) {
                        Log.infof("oidc confirmation refused (waiting: %s, fresh: %s)", waiting.isPresent(), fresh);
                        return onwards(NOT_CONFIRMED);
                    }
                    this.passkeyConfirmation.confirm(found.getId(), context);
                    return onwards(CONFIRMED);
                });
    }

    /** {@code auth_time} in seconds since 1970 — as a number or a JSON number, depending on how the token was read; null without. */
    static Instant authTime(final Object claim) {
        if (claim instanceof final Number seconds) {
            return Instant.ofEpochSecond(seconds.longValue());
        }
        if (claim instanceof final JsonNumber seconds) {
            return Instant.ofEpochSecond(seconds.longValue());
        }
        return null;
    }

    /** The person of an invitation connects: checked, remembered for the way back, then off to the provider. */
    @GET
    @Path("/connect")
    @PermitAll
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> connect(@QueryParam("token") final String token, final RoutingContext context) {
        final Uni<Boolean> provider = this.oidcSettingsService.active().map(Optional::isPresent);
        return provider
                .call(present -> present ? this.oidcLoginService.requireInviteConnectable(token) : Uni.createFrom().voidItem())
                .map(present -> {
                    if (!present) {
                        return onwards(FAILED);
                    }
                    this.oidcConnections.forInvite(token, context);
                    return onwards(LOGIN);
                })
                .onFailure().recoverWithItem(failure -> {
                    Log.infof("oidc connect refused: %s", failure.getMessage());
                    return onwards(FAILED);
                });
    }

    private Uni<AppUser> person(final Optional<OidcConnections.Waiting> waiting, final String issuer, final String subject) {
        if (waiting.isEmpty()) {
            return this.oidcLoginService.person(issuer, subject);
        }
        if (this.updateLock.active()) {
            // the way back of a failed update would remove the connection again; an invitation stays usable
            return Uni.createFrom().failure(ApiErrors.conflict("update.running"));
        }
        final OidcConnections.Waiting found = waiting.get();
        switch (found.kind()) {
            case INVITE -> {
                return this.oidcLoginService.connectWithInvite(found.inviteToken(), issuer, subject);
            }
            case CONNECT -> {
                return this.oidcLoginService.connectUser(found.userId(), issuer, subject);
            }
            case CONFIRM -> {
                // a confirmation comes back to its own path, never here: nobody signs in by it
                return Uni.createFrom().nullItem();
            }
        }
        throw new IllegalStateException("unknown kind " + found.kind());
    }

    /**
     * A page that goes on to {@code target} at once, without script. Not a redirect: the provider sent the browser here from its own site, and a
     * redirect would carry that on — the browser would hold back CaYu's session cookie (SameSite=Strict) on the admin and show the sign-in again.
     */
    static String onwards(final String target) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta http-equiv=\"refresh\" content=\"0;url=" + target
                + "\"><title>CaYu</title></head><body><a href=\"" + target + "\">CaYu</a></body></html>";
    }
}
