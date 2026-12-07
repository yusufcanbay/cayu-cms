package de.cayu.cms.core.area.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.control.Area;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;

/** The area of the person asking (ticket #34): the admin hides what the server would refuse anyway. */
@Path("/api/admin/area")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class AreaAdminResource {

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    /** whole: everything; otherwise areaPages (the tops) and pages (all pages in the areas). */
    @GET
    public Uni<Area> get() {
        return this.areaService.of(this.identity);
    }
}
