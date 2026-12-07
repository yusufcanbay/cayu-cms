package de.cayu.cms.core.ai.boundary;

import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.boundary.InArea;
import de.cayu.cms.core.ai.control.AiCheckService;
import de.cayu.cms.core.ai.control.AiFailure;
import de.cayu.cms.core.ai.control.AiSettingsService;
import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;

/**
 * The AI check: switched on and set by admins (it sends pages to another service), used by everyone who edits — only
 * on request, one page at a time.
 */
@Path("/api/admin/accessibility/ai")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class AiAdminResource {

    @Inject
    AiSettingsService aiSettingsService;

    @Inject
    AiCheckService aiCheckService;

    @GET
    @Path("/settings")
    public Uni<AiSettingsDto> getSettings() {
        return this.aiSettingsService.get();
    }

    @PUT
    @Confirmed
    @Path("/settings")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<AiSettingsDto> saveSettings(@NotNull @Valid final AiSettingsDto settings) {
        return this.aiSettingsService.save(settings);
    }

    @GET
    @Path("/status")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<AiStatusDto> getStatus() {
        return this.aiSettingsService.status();
    }

    /** The AI's view of the draft of one page in one view; {@code lang}: of the answer. */
    @POST
    @InArea
    @Path("/pages/{id}")
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<AiCheckDto> check(@PathParam("id") final UUID id, @QueryParam("view") final String view,
                                 @QueryParam("lang") final String lang) {
        return this.aiCheckService.check(id, view, lang)
                .onFailure(AiFailure.class).transform(failure -> ((AiFailure) failure).toApiError());
    }
}
