package de.cayu.cms.core.health.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.health.control.WarningSettings;

/** Where the mails of a warning go (Settings → Mail) — whoever changes it decides who hears of a problem, so it is confirmed like the mail server. */
@Path("/api/admin/settings/warnings")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class WarningsAdminResource {

    @Inject
    WarningSettings warningSettings;

    @GET
    public Uni<WarningsDto> get() {
        return this.warningSettings.get();
    }

    @PUT
    @Confirmed
    public Uni<WarningsDto> save(@NotNull @Valid final WarningsDto dto) {
        return this.warningSettings.save(dto);
    }
}
