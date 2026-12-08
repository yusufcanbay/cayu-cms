package de.cayu.cms.core.event.boundary;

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
import de.cayu.cms.core.event.control.EventCategoryService;
import de.cayu.cms.core.event.control.EventRights;

/** The categories of dates: everyone sees them (to choose one), changed only by people who may change every date. */
@Path("/api/admin/event-categories")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EventCategoryAdminResource {

    @Inject
    EventCategoryService categoryService;

    @Inject
    EventRights eventRights;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<EventCategoryDto>> getAll() {
        return this.categoryService.findAll();
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final EventCategoryDto dto) {
        final Uni<Void> all = this.eventRights.requireAll(this.identity);
        return all.flatMap(_ -> this.categoryService.create(dto)).map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @PUT
    @Path("/{id}")
    public Uni<EventCategoryDto> update(@PathParam("id") final UUID id, @NotNull @Valid final EventCategoryDto dto) {
        final Uni<Void> all = this.eventRights.requireAll(this.identity);
        return all.flatMap(_ -> this.categoryService.update(id, dto));
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> all = this.eventRights.requireAll(this.identity);
        return all.flatMap(_ -> this.categoryService.delete(id)).map(_ -> Response.noContent().build());
    }
}
