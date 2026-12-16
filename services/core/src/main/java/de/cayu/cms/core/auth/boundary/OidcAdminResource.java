package de.cayu.cms.core.auth.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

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

    @GET
    public Uni<OidcSettingsDto> get() {
        return this.oidcSettingsService.get();
    }

    @PUT
    @Confirmed
    public Uni<OidcSettingsDto> save(@NotNull @Valid final OidcSettingsDto dto) {
        return this.oidcSettingsService.save(dto);
    }

    /** No provider set here any more. */
    @DELETE
    @Confirmed
    public Uni<OidcSettingsDto> reset() {
        return this.oidcSettingsService.reset();
    }
}
