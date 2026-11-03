package de.cayu.cms.core.publish.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * Manual rebuild of the public website, e.g. after a theme update. Access control follows with the login (phase 3).
 */
@Path("/api/admin/site")
@RolesAllowed(Role.ADMIN_NAME)
public class SiteAdminResource {

    @Inject
    SiteGenerator siteGenerator;

    @POST
    @Path("/generate")
    public Uni<Response> generate() {
        return this.siteGenerator.generate().map(ignored -> Response.noContent().build());
    }
}
