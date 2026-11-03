package de.cayu.cms.core.audit.boundary;

import java.util.List;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.auth.entity.Role;

/**
 * The log of changes (who did what, when) — newest first, older ones page by page. Admins only.
 */
@Path("/api/admin/audit")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class AuditAdminResource {

    static final int PAGE_SIZE = 100;

    @Inject
    AuditService auditService;

    /** {@code before} = id of the last entry already shown. */
    @GET
    public Uni<List<AuditEventDto>> getRecent(@QueryParam("before") final UUID before) {
        return this.auditService.findRecent(before, PAGE_SIZE);
    }
}
