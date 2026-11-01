package de.cayu.cms.core.accessibility.boundary;

import de.cayu.cms.core.accessibility.control.AccessibilityHint;
import de.cayu.cms.core.accessibility.control.AccessibilityService;
import de.cayu.cms.core.auth.entity.Role;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.util.List;
import java.util.UUID;

/** Hints on the accessibility of the content — of one page, or of the whole website. Only hints, nothing is refused. */
@Path("/api/admin/accessibility")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class AccessibilityAdminResource {

    @Inject
    AccessibilityService accessibilityService;

    @GET
    public Uni<List<PageHintsDto>> getForSite() {
        return this.accessibilityService.forSite();
    }

    @GET
    @Path("/pages/{id}")
    public Uni<List<AccessibilityHint>> getForPage(@PathParam("id") final UUID id, @QueryParam("view") final String view) {
        return this.accessibilityService.forPage(id, view);
    }
}
