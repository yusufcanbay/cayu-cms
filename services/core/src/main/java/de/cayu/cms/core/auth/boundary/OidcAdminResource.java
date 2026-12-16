package de.cayu.cms.core.auth.boundary;

import java.util.Map;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.OidcCheck;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.entity.Role;

/** The OIDC provider people may sign in with (#33), set by admins — unless the installation gives one. */
@Path("/api/admin/settings/oidc")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class OidcAdminResource {

    @Inject
    OidcSettingsService oidcSettingsService;

    @Inject
    OidcCheck oidcCheck;

    @GET
    public Uni<OidcSettingsDto> get() {
        return this.oidcSettingsService.get();
    }

    @PUT
    @Confirmed
    public Uni<OidcSettingsDto> save(@NotNull @Valid final OidcSettingsDto dto) {
        return this.oidcSettingsService.save(dto);
    }

    /** The provider answers at the address as typed and names itself by it — before saving, so a typing mistake shows at once. */
    @POST
    @Path("/test")
    public Uni<Map<String, Boolean>> test(@NotNull @Valid final OidcSettingsDto dto) {
        return this.oidcCheck.check(dto.issuer().strip()).map(_ -> Map.of("reachable", true));
    }

    /** No provider set here any more. */
    @DELETE
    @Confirmed
    public Uni<OidcSettingsDto> reset() {
        return this.oidcSettingsService.reset();
    }
}
