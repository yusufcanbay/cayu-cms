package de.cayu.cms.core.map.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.map.control.MapService;

/**
 * Creates the picture of a map from an address — the one and only call to an outside server (OpenStreetMap), and only
 * when someone asks for it in the editor.
 */
@Path("/api/admin/maps")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class MapAdminResource {

    @Inject
    MapService mapService;

    @POST
    public Uni<Response> create(@NotNull @Valid final MapRequestDto request) {
        final String language = request.language() != null ? Languages.base(request.language()) : "de";
        return this.mapService.create(request.address(), language)
                .map(map -> Response.status(Response.Status.CREATED).entity(map).build());
    }
}
