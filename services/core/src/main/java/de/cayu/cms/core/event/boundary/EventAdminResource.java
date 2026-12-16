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
import de.cayu.cms.core.event.control.EventRights;
import de.cayu.cms.core.event.control.EventScope;
import de.cayu.cms.core.event.control.EventService;
import de.cayu.cms.core.event.control.RegistrationWaitlist;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * The dates of the calendar (ticket #32) — content, so the editorial team too, within its categories. Every change rebuilds the website: a date
 * applies at once in every events block that shows the calendar, like an address.
 */
@Path("/api/admin/events")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EventAdminResource {

    @Inject
    EventService eventService;

    @Inject
    EventRights eventRights;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    RegistrationWaitlist registrationWaitlist;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<EventDto>> getAll() {
        return this.eventService.findAll(this.identity);
    }

    /** Which dates the person may change — the admin offers only these categories and the buttons for categories only with {@code all}. */
    @GET
    @Path("/scope")
    public Uni<EventScope> scope() {
        return this.eventRights.of(this.identity);
    }

    @GET
    @Path("/{id}")
    public Uni<EventDto> get(@PathParam("id") final UUID id) {
        return this.eventService.find(this.identity, id);
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final EventDto dto) {
        final Uni<EventDto> created = this.eventService.create(this.identity, dto);
        return created.call(this.siteGenerator::generate).map(event -> Response.status(Response.Status.CREATED).entity(event).build());
    }

    @PUT
    @Path("/{id}")
    public Uni<EventDto> update(@PathParam("id") final UUID id, @NotNull @Valid final EventDto dto) {
        final Uni<EventDto> updated = this.eventService.update(this.identity, id, dto);
        // more places, or the waiting list on: whoever waits and fits now moves up
        return updated.call(() -> this.registrationWaitlist.moveUp(id)).call(this.siteGenerator::generate);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> deleted = this.eventService.delete(this.identity, id);
        return deleted.call(this.siteGenerator::generate).map(_ -> Response.noContent().build());
    }
}
