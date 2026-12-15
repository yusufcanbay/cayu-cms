package de.cayu.cms.core.footer.boundary;

import tools.jackson.databind.JsonNode;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.publish.control.SiteGenerator;

/**
 * The footer of every page (ticket #45): only admins change it, in the editor beside any page. Saving keeps a draft (the editor preview shows it),
 * publishing puts it online and rebuilds the website.
 */
@Path("/api/admin/footer")
@RolesAllowed(Role.ADMIN_NAME)
@Produces(MediaType.APPLICATION_JSON)
public class FooterAdminResource {

    @Inject
    FooterService footerService;

    @Inject
    SiteGenerator siteGenerator;

    @GET
    public Uni<FooterDto> get() {
        return this.footerService.draft();
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<FooterDto> save(@NotNull final JsonNode footer) {
        return this.footerService.save(footer);
    }

    /** Draft and online footer exactly as stored (null: never saved). */
    @GET
    @Path("/stored")
    public Uni<FooterStoredDto> stored() {
        return this.footerService.storedAsIs();
    }

    /** Puts both back as {@link #stored()} gave them, then rebuilds the website. */
    @PUT
    @Path("/stored")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<FooterStoredDto> restore(@NotNull final FooterStoredDto stored) {
        final Uni<Void> restored = this.footerService.restore(stored);
        return restored.call(this.siteGenerator::generate).flatMap(_ -> this.footerService.storedAsIs());
    }

    /**
     * {@code build=false}: the website is built by what follows — an admin publishing a page publishes a changed footer first, then the page, and
     * the website is built once.
     */
    @POST
    @Path("/publish")
    public Uni<FooterDto> publish(@QueryParam("build") @DefaultValue("true") final boolean build) {
        final Uni<FooterDto> published = this.footerService.publish();
        if (!build) {
            return published;
        }
        return published.call(this.siteGenerator::generate);
    }
}
