package de.cayu.cms.core.pinboard.boundary;

import java.util.List;
import java.util.UUID;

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
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.pinboard.control.PinboardService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * The notes of the pinboard (ticket #55) — content, so the editorial team too, but nobody limited to areas: the pinboard belongs to the whole website.
 * Every change rebuilds the website: a note shows at once in every pinboard block.
 */
@Path("/api/admin/pinboard-notes")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PinboardAdminResource {

    @Inject
    PinboardService pinboardService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<PinboardNoteDto>> getAll() {
        return this.pinboardService.findAll(this.identity);
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final PinboardNoteDto dto) {
        final Uni<PinboardNoteDto> created = this.pinboardService.create(this.identity, dto);
        return created.call(this.siteGenerator::generate).map(note -> Response.status(Response.Status.CREATED).entity(note).build());
    }

    @PUT
    @Path("/{id}")
    public Uni<PinboardNoteDto> update(@PathParam("id") final UUID id, @NotNull @Valid final PinboardNoteDto dto) {
        final Uni<PinboardNoteDto> updated = this.pinboardService.update(this.identity, id, dto);
        return updated.call(this.siteGenerator::generate);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> deleted = this.pinboardService.delete(this.identity, id);
        return deleted.call(this.siteGenerator::generate).map(_ -> Response.noContent().build());
    }
}
