package de.cayu.cms.core.form.boundary;

import java.util.List;
import java.util.Map;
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

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.form.control.FormBlockedService;
import de.cayu.cms.core.form.control.FormDeliveryService;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.form.control.FormTargetService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * Forms. Admins edit them (recipient addresses!); editors may list them to put one on a page.
 */
@Path("/api/admin/forms")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class FormAdminResource {

    @Inject
    FormBlockedService formBlockedService;

    @Inject
    FormService formService;

    @Inject
    FormDeliveryService formDeliveryService;

    @Inject
    FormTargetService formTargetService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<List<FormDto>> getAll() {
        return this.formService.findAll();
    }

    /** Spam held off in the last 30 days, per form id (forms without any are left out). */
    @GET
    @Path("/blocked")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<Map<UUID, Integer>> getBlocked() {
        return this.formBlockedService.lastDays();
    }

    @GET
    @Path("/{id}")
    public Uni<FormDto> getById(@PathParam("id") final UUID id) {
        return this.formService.findById(id);
    }

    /** A new form sets where its answers go → confirmation; changing it later only when the recipient changes. */
    @POST
    @Confirmed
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

    /** Where the answers go: by mail, or as signed JSON to a webhook. */
    @GET
    @Path("/{id}/delivery")
    public Uni<FormDeliveryDto> getDelivery(@PathParam("id") final UUID id) {
        return this.formDeliveryService.get(id);
    }

    @PUT
    @Confirmed
    @Path("/{id}/delivery")
    public Uni<FormDeliveryDto> saveDelivery(@PathParam("id") final UUID id, @NotNull @Valid final FormDeliveryDto dto) {
        return this.formDeliveryService.save(id, dto);
    }

    /** A new key for the signature of the webhook. */
    @POST
    @Confirmed
    @Path("/{id}/delivery/secret")
    @Consumes(MediaType.WILDCARD)
    public Uni<FormDeliveryDto> newSecret(@PathParam("id") final UUID id) {
        return this.formDeliveryService.newSecret(id);
    }

    /** A sending with made-up answers to the webhook — its status code, or why it did not take it. */
    @POST
    @Path("/{id}/delivery/test")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, Integer>> testDelivery(@PathParam("id") final UUID id) {
        return this.formDeliveryService.test(id);
    }

    /** More targets of the form (besides its own), chosen by pages at their form block. */
    @GET
    @Path("/{id}/targets")
    public Uni<List<FormTargetDto>> getTargets(@PathParam("id") final UUID id) {
        return this.formTargetService.list(id);
    }

    @POST
    @Confirmed
    @Path("/{id}/targets")
    public Uni<Response> createTarget(@PathParam("id") final UUID id, @NotNull @Valid final FormTargetDto dto) {
        return this.formTargetService.create(id, dto).map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @PUT
    @Confirmed
    @Path("/{id}/targets/{targetId}")
    public Uni<FormTargetDto> updateTarget(@PathParam("id") final UUID id, @PathParam("targetId") final UUID targetId,
                                           @NotNull @Valid final FormTargetDto dto) {
        return this.formTargetService.update(id, targetId, dto);
    }

    @DELETE
    @Path("/{id}/targets/{targetId}")
    public Uni<Response> deleteTarget(@PathParam("id") final UUID id, @PathParam("targetId") final UUID targetId) {
        return this.formTargetService.delete(id, targetId).map(ignored -> Response.noContent().build());
    }

    @POST
    @Confirmed
    @Path("/{id}/targets/{targetId}/secret")
    @Consumes(MediaType.WILDCARD)
    public Uni<FormTargetDto> newTargetSecret(@PathParam("id") final UUID id, @PathParam("targetId") final UUID targetId) {
        return this.formTargetService.newSecret(id, targetId);
    }

    @POST
    @Path("/{id}/targets/{targetId}/test")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, Integer>> testTarget(@PathParam("id") final UUID id, @PathParam("targetId") final UUID targetId) {
        return this.formTargetService.test(id, targetId);
    }
}
