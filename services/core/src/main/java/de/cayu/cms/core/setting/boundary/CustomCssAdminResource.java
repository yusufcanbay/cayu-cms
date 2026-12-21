package de.cayu.cms.core.setting.boundary;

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
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.setting.control.CustomCss;

/** Own CSS for experts (ticket #20) — admins only: it can change every part of the website, the accessibility check then sees less. */
@Path("/api/admin/settings/custom-css")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class CustomCssAdminResource {

    @Inject
    CustomCss customCss;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<CustomCssDto> get() {
        return this.customCss.get();
    }

    /** Saved (checked, see CustomCss.problem): the website is made again, with custom.css or without it. */
    @PUT
    public Uni<CustomCssDto> save(@NotNull final CustomCssDto dto) {
        return this.customCss.save(dto).call(this.siteGenerator::generate);
    }
}
