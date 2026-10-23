package de.cayu.cms.core.form.boundary;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.publish.control.SiteGenerator;
import io.smallrye.mutiny.Uni;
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

import java.util.List;
import java.util.UUID;

/**
 * Forms. Admins edit them (recipient addresses!); editors may list them to put one on a page.
 */
@Path("/api/admin/forms")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class FormAdminResource {

    @Inject
    FormService formService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<List<FormDto>> getAll() {
        return this.formService.findAll();
    }

    @GET
    @Path("/{id}")
    public Uni<FormDto> getById(@PathParam("id") final UUID id) {
        return this.formService.findById(id);
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final FormSaveDto dto) {
        return this.formService.create(dto).map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    /** Forms are part of published pages → rebuild. */
    @PUT
    @Path("/{id}")
    public Uni<FormDto> update(@PathParam("id") final UUID id, @NotNull @Valid final FormSaveDto dto) {
        return this.formService.update(id, dto).call(this.siteGenerator::generate);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        return this.formService.delete(id).map(ignored -> Response.noContent().build());
    }
}
