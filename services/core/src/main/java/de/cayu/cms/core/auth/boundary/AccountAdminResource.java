package de.cayu.cms.core.auth.boundary;

import de.cayu.cms.core.auth.control.PasskeyService;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;
import java.util.UUID;

/**
 * The signed-in person's own devices ("Meine Anmeldung"): for admins and editors alike. Adding and removing need a
 * fresh passkey confirmation — a stolen session must not bring its own device.
 */
@Path("/api/admin/account/passkeys")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class AccountAdminResource {

    @Inject
    PasskeyService passkeyService;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<PasskeyDto>> getAll() {
        return this.passkeyService.list(this.me());
    }

    @POST
    @Confirmed
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> add(final String body, final RoutingContext context) {
        final JsonObject credential;
        try {
            credential = new JsonObject(body);
        } catch (final DecodeException | NullPointerException _) {
            throw ApiErrors.badRequest("auth.invalidPasskey");
        }
        return this.passkeyService.add(this.me(), credential, context)
                .map(added -> Response.status(Response.Status.CREATED).entity(added).build());
    }

    @DELETE
    @Confirmed
    @Path("/{credentialId}")
    public Uni<Response> remove(@PathParam("credentialId") final String credentialId) {
        final UUID me = this.me();
        return this.passkeyService.remove(me, credentialId, me).map(_ -> Response.noContent().build());
    }

    private UUID me() {
        return UserIds.parse(this.identity.getPrincipal().getName());
    }
}
