package de.cayu.cms.core.event.boundary;

import java.util.List;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.event.control.RegistrationAdminService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/** Who signed up for which date (ticket #31) — for those who may change the date (rights per category). */
@Path("/api/admin/registrations")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
public class RegistrationAdminResource {

    @Inject
    RegistrationAdminService registrationAdminService;

    @Inject
    SecurityIdentity identity;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<List<RegistrationListDto.Overview>> overview() {
        return this.registrationAdminService.overview(this.identity);
    }

    @GET
    @Path("/{eventId}")
    public Uni<RegistrationListDto.Details> details(@PathParam("eventId") final UUID eventId) {
        return this.registrationAdminService.details(this.identity, eventId);
    }

    @DELETE
    @Path("/{eventId}/{registrationId}")
    public Uni<Void> remove(@PathParam("eventId") final UUID eventId, @PathParam("registrationId") final UUID registrationId) {
        final Uni<Void> removed = this.registrationAdminService.remove(this.identity, eventId, registrationId);
        // the place is free again: the website shows it
        return removed.call(this.siteGenerator::generate);
    }
}
