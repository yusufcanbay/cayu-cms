package de.cayu.cms.core.auth.boundary;

import java.util.Optional;

import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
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
import de.cayu.cms.core.auth.control.OidcLoginService;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.SetupCode;
import de.cayu.cms.core.auth.entity.AppUser;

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
        final OidcConnections.Waiting found = waiting.get();
        if (found.inviteToken() != null) {
            return this.oidcLoginService.connectWithInvite(found.inviteToken(), issuer, subject);
        }
        return this.oidcLoginService.connectUser(found.userId(), issuer, subject);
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
