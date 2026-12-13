package de.cayu.cms.core.auth.boundary;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.PasskeyService;
import de.cayu.cms.core.auth.control.PasswordLoginService;
import de.cayu.cms.core.auth.control.SessionService;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.Role;

/**
 * The signed-in person's own devices ("Meine Anmeldung"): for admins and editors alike. Adding and removing need a
 * fresh passkey confirmation — a stolen session must not bring its own device.
 */
@Path("/api/admin/account")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class AccountAdminResource {

    /** Name of the new recovery codes in the answer. */
    private static final String RECOVERY_CODES = "recoveryCodes";

    @Inject
    PasskeyService passkeyService;

    @Inject
    SessionService sessionService;

    @Inject
    PasswordLoginService passwordLoginService;

    @Inject
    SecurityIdentity identity;

    @GET
    @Path("/passkeys")
    public Uni<List<PasskeyDto>> getAll() {
        return this.passkeyService.list(this.me());
    }

    @POST
    @Confirmed
    @Path("/passkeys")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> add(final String body, final RoutingContext context) {
        final JsonObject credential = PasskeyBody.parsed(body, "auth.invalidPasskey");
        return this.passkeyService.add(this.me(), credential, context)
                .map(added -> Response.status(Response.Status.CREATED).entity(added).build());
    }

    /** A lost device: removed, and all other sessions end (one may be open there) — this browser stays signed in. */
    @DELETE
    @Confirmed
    @Path("/passkeys/{credentialId}")
    public Uni<Response> remove(@PathParam("credentialId") final String credentialId, final RoutingContext context) {
        final UUID me = this.me();
        return this.passkeyService.remove(me, credentialId, me)
                .invoke(generation -> this.sessionService.keep(me, generation, context))
                .map(_ -> Response.noContent().build());
    }

    /** Passkeys and password + code of the signed-in person — what "Meine Anmeldung" and the confirmation offer. */
    @GET
    @Path("/sign-in-ways")
    public Uni<SignInWaysDto> signInWays() {
        final UUID me = this.requireMe();
        return this.passwordLoginService.signInWays(me);
    }

    /** New recovery codes (the old ones are void), shown this once. */
    @POST
    @Confirmed
    @Path("/recovery-codes")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, List<String>>> newRecoveryCodes() {
        final UUID me = this.requireMe();
        return this.passwordLoginService.newRecoveryCodes(me).map(codes -> Map.of(RECOVERY_CODES, codes));
    }

    /** A new secret for the authenticator app, to add password + code (ticket #4) — nothing is stored until the code comes back. */
    @GET
    @Path("/totp")
    public Uni<TotpSetupDto> totp() {
        return this.passwordLoginService.totpForUser(this.requireMe());
    }

    /** Password + code added or changed (for a computer without passkeys); new recovery codes, shown this once. This browser stays signed in. */
    @POST
    @Confirmed
    @Path("/password-login")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, List<String>>> setUpPassword(@NotNull @Valid final PasswordSetupDto dto, final RoutingContext context) {
        final UUID me = this.requireMe();
        return this.passwordLoginService.setUp(me, dto)
                .invoke(done -> this.sessionService.keep(me, done.sessionGeneration(), context))
                .map(done -> Map.of(RECOVERY_CODES, done.recoveryCodes()));
    }

    /** Password + code removed — only while a passkey is left. Other sessions end, this one stays. */
    @DELETE
    @Confirmed
    @Path("/password-login")
    public Uni<Response> removePassword(final RoutingContext context) {
        final UUID me = this.requireMe();
        return this.passwordLoginService.remove(me)
                .invoke(generation -> this.sessionService.keep(me, generation, context))
                .map(_ -> Response.noContent().build());
    }

    /** Signed in somewhere else, e.g. on a lost phone: those sessions end, this one stays. */
    @POST
    @Path("/sign-out-others")
    @Consumes(MediaType.WILDCARD)
    public Uni<Response> signOutOthers(final RoutingContext context) {
        final UUID me = this.requireMe();
        return this.sessionService.endOthers(me, context).map(_ -> Response.noContent().build());
    }

    /** The signed-in person — the admin token is nobody with a sign-in of their own. */
    private UUID requireMe() {
        final UUID me = this.me();
        if (me == null) {
            throw new NotFoundException();
        }
        return me;
    }

    private UUID me() {
        return UserIds.parse(this.identity.getPrincipal().getName());
    }
}
