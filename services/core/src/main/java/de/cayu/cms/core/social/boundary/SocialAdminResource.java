package de.cayu.cms.core.social.boundary;

import java.util.List;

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

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.social.control.SocialService;

/** The website's social media links (ticket #28), in the settings of the website — every change rebuilds the website, the footer shows them. */
@Path("/api/admin/social")
@RolesAllowed(Role.ADMIN_NAME)
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class SocialAdminResource {

    @Inject
    SocialService socialService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<List<SocialLinkDto>> getAll() {
        return this.socialService.findAll();
    }

    @PUT
    public Uni<List<SocialLinkDto>> save(@NotNull final List<@NotNull @Valid SocialLinkDto> links) {
        return this.socialService.save(links).call(this.siteGenerator::generate);
    }
}
