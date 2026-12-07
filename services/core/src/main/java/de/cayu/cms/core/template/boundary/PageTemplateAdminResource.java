package de.cayu.cms.core.template.boundary;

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
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.template.control.PageTemplateService;

/**
 * Page templates for "Neue Seite": built-in ones and own ones ("save this page as a template").
 */
@Path("/api/admin/page-templates")
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
@Produces(MediaType.APPLICATION_JSON)
public class PageTemplateAdminResource {

    @Inject
    PageTemplateService pageTemplateService;

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    @GET
    public Uni<List<PageTemplateDto>> getAll() {
        return this.pageTemplateService.findAll();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Response> create(@NotNull @Valid final PageTemplateCreateDto dto) {
        // the page templates are the whole website's: not for people with areas
        final Uni<Void> whole = this.areaService.requireWhole(this.identity);
        return whole.flatMap(_ -> this.pageTemplateService.create(dto))
                .map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        final Uni<Void> whole = this.areaService.requireWhole(this.identity);
        return whole.flatMap(_ -> this.pageTemplateService.delete(id)).map(ignored -> Response.noContent().build());
    }
}
