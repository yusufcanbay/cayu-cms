package de.cayu.cms.core.sitetemplate.boundary;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.sitetemplate.control.SiteTemplateService;
import de.cayu.cms.core.sitetemplate.control.SiteTemplates;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;
import java.util.Map;

/** Whole websites to start from — chosen while the website is still empty. Admins only. */
@Path("/api/admin/site-templates")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class SiteTemplateAdminResource {

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    SiteTemplateService siteTemplateService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    SiteLaunch siteLaunch;

    /** The templates (key, its photo) and whether one can still be applied (no page yet). */
    @GET
    public Uni<Map<String, Object>> list() {
        final List<Map<String, String>> templates = this.siteTemplates.all().entrySet().stream()
                .map(entry -> Map.of("key", entry.getKey(), "photo", entry.getValue().path("photo").asText()))
                .toList();
        return this.siteTemplateService.available().map(available -> Map.of("available", available, "templates", templates));
    }

    /** The photo shown on a template's tile. */
    @GET
    @Path("/{key}/photo")
    @Produces("image/jpeg")
    public Response photo(@PathParam("key") final String key) {
        final String file = this.siteTemplates.find(key).map(template -> template.path("photo").asText()).orElseThrow(NotFoundException::new);
        return Response.ok(this.siteTemplates.bytes(key, file)).header("Cache-Control", "private, max-age=86400").build();
    }

    /** Builds the website from the template — only while it has no page yet. */
    @POST
    @Path("/{key}/apply")
    public Uni<SiteTemplateService.Applied> apply(@PathParam("key") final String key, @NotNull @Valid final SiteBasicsDto basics) {
        return this.siteTemplateService.apply(key, basics).call(this.siteGenerator::generate);
    }

    /** A website from a template that is not online yet: its legal pages and whether they are filled in. */
    @GET
    @Path("/launch")
    public Uni<SiteLaunch.Status> launchStatus() {
        return this.siteLaunch.status();
    }

    /**
     * Puts the website online — every complete page — once legal notice and privacy policy are filled in and the person
     * confirmed being responsible for them.
     */
    @POST
    @Path("/launch")
    public Uni<Map<String, Integer>> launch(@NotNull final LaunchDto launch) {
        if (!launch.legalConfirmed()) {
            throw ApiErrors.badRequest("siteTemplate.legalNotConfirmed");
        }
        return this.siteLaunch.launch().call(this.siteGenerator::generate).map(published -> Map.of("published", published));
    }
}
