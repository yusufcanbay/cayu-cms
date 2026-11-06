package de.cayu.cms.core.health.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Uninterrupted;
import de.cayu.cms.core.health.control.HealthService;

/** The state behind the website (Settings → State of the server) — the same checks Docker reads at /q/health/ready, which is closed to the outside. */
@Path("/api/admin/health")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class HealthAdminResource {

    @Inject
    HealthService healthService;

    @GET
    public Uni<HealthDto> get() {
        // the settings page may be left while it checks: the check of the database finishes all the same
        final Uni<HealthDto> report = this.healthService.report();
        return Uninterrupted.of(report);
    }
}
