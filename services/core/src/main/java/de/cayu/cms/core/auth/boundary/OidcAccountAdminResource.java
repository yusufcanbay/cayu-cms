package de.cayu.cms.core.auth.boundary;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import de.cayu.cms.core.auth.control.OidcConnections;
import de.cayu.cms.core.auth.control.OidcLoginService;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;

/**
 * The signed-in person and the login of the provider (#33, "Meine Anmeldung"): connected or not, connect, separate. Connecting and separating need a
 * fresh confirmation — a stolen session must not bring its own login.
 */
@Path("/api/admin/account/oidc")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class OidcAccountAdminResource {

    /** Name in the answer: where the browser goes next. */
    private static final String GO = "go";

    @Inject
    OidcLoginService oidcLoginService;

    @Inject
    OidcSettingsService oidcSettingsService;

    @Inject
    OidcConnections oidcConnections;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<OidcAccountDto> get() {
        final UUID me = this.me();
        final Uni<Optional<OidcSettingsService.Provider>> provider = this.oidcSettingsService.active();
        return provider.flatMap(found -> this.oidcLoginService.isConnected(me)
                .map(connected -> new OidcAccountDto(found.isPresent(), found.map(OidcSettingsService.Provider::name).orElse(null), connected)));
    }

    /** Connecting starts: remembered for the way back; the answer says where the browser goes next (to the provider). */
    @POST
    @Confirmed
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, String>> connect(final RoutingContext context) {
        final UUID me = this.me();
        final Uni<Optional<OidcSettingsService.Provider>> provider = this.oidcSettingsService.active();
        return provider.map(found -> {
            if (found.isEmpty()) {
                throw ApiErrors.conflict("oidc.notSetUp");
            }
            this.oidcConnections.forUser(me, context);
            return Map.of(GO, OidcResource.LOGIN);
        });
    }

    /** Confirming by signing in at the provider again, instead of a passkey: remembered for the way back; the answer says where the browser goes. */
    @POST
    @Path("/confirm")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, String>> confirm(final RoutingContext context) {
        final UUID me = this.me();
        final Uni<Boolean> connected = this.oidcLoginService.isConnected(me);
        return connected.map(found -> {
            if (!found) {
                throw ApiErrors.conflict("oidc.notConnected");
            }
            this.oidcConnections.forConfirmation(me, context);
            return Map.of(GO, OidcResource.CONFIRM);
        });
    }

    /** Separated from the login — only while a passkey or password + code is left. */
    @DELETE
    @Confirmed
    public Uni<Response> disconnect() {
        return this.oidcLoginService.disconnect(this.me()).map(_ -> Response.noContent().build());
    }

    /** The signed-in person — not the admin token of scripts, which is nobody's. */
    private UUID me() {
        final UUID me = UserIds.parse(this.identity.getPrincipal().getName());
        if (me == null) {
            throw new NotFoundException();
        }
        return me;
    }
}
