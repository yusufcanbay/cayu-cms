package de.cayu.cms.core.publish.boundary;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.publish.control.FrameSettings;
import de.cayu.cms.core.publish.control.SiteGenerator;

/** The switch of the frame for other programs under the same domain (assets/frame-<lang>.json) — admins only, off by default. */
@Path("/api/admin/settings/frame")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class FrameAdminResource {

    @Inject
    FrameSettings frameSettings;

    @Inject
    SiteGenerator siteGenerator;

    /** The switch. */
    public record FrameDto(boolean enabled) {
    }

    @GET
    public Uni<FrameDto> get() {
        return this.frameSettings.enabled().map(FrameDto::new);
    }

    /** Switched: the website is made again, with the files of the frame or without them. */
    @PUT
    public Uni<FrameDto> save(@NotNull final FrameDto dto) {
        return this.frameSettings.save(dto.enabled())
                .call(this.siteGenerator::generate)
                .map(FrameDto::new);
    }
}
