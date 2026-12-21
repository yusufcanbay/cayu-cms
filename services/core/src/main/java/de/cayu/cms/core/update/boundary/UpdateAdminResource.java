package de.cayu.cms.core.update.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.update.control.UpdateState;

/**
 * The version of CaYu (Settings → Version): what runs, what is new — and "update now" for a version with new features, which needs a person
 * (fixes come at night by themselves). Starting an update changes the whole website, so it is confirmed with the passkey like the mail server.
 */
@Path("/api/admin/update")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class UpdateAdminResource {

    @Inject
    UpdateState updateState;

    @GET
    public UpdateDto get() {
        return this.updateState.read();
    }

    @POST
    @Confirmed
    public UpdateDto request(@NotNull @Valid final UpdateRequest request) {
        if (!this.updateState.request(request.version())) {
            // the offer changed meanwhile (updated at night, or by hand): the admin loads the new state
            throw ApiErrors.conflict("update.notOffered");
        }
        return this.updateState.read();
    }
}
