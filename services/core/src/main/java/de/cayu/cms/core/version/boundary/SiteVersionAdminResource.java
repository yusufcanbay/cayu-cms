package de.cayu.cms.core.version.boundary;

import java.util.Map;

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

import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.boundary.Confirmed;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Uninterrupted;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.review.control.ReviewMail;
import de.cayu.cms.core.sitetemplate.boundary.TemplateSaveDto;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.version.control.SiteVersions;

/**
 * A new version of the website beside the one online (see {@link SiteVersions}). Admins only; going online and going back replace a whole website, so
 * they need a fresh passkey.
 */
@Path("/api/admin/site-version")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed(Role.ADMIN_NAME)
public class SiteVersionAdminResource {

    @Inject
    SiteVersions siteVersions;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    ReviewMail reviewMail;

    /** Editors see it too: they work on the new version, and should know that outside nothing changes yet. */
    @GET
    @RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
    public Uni<SiteVersions.Status> status() {
        return this.siteVersions.status();
    }

    /** Starts a new version: the website online stays outside as it is, the admin starts empty. */
    @POST
    @Consumes(MediaType.WILDCARD)
    public Uni<SiteVersions.Status> start() {
        // runs to its end when the tab is closed: half started, the website online would be emptied but not kept
        final Uni<Void> started = Uninterrupted.of(this.siteVersions.start());
        return started.chain(() -> this.siteVersions.status());
    }

    /** The new version goes online; how many pages went online. */
    @POST
    @Confirmed
    @Path("/online")
    @Consumes(MediaType.WILDCARD)
    public Uni<Map<String, Integer>> online() {
        // runs to its end when the tab is closed: else published, but the website outside not written anew
        final Uni<SiteLaunch.Launched> work = this.siteVersions.goOnline()
                .call(this.siteGenerator::generate)
                // the mails say "online": only once the website is made
                .call(launched -> this.reviewMail.allPublished(launched.reviewed()));
        final Uni<SiteLaunch.Launched> online = Uninterrupted.of(work);
        return online.map(launched -> Map.of("published", launched.published()));
    }

    /** The new version put aside as an own template ({@code name}), the website online back in the admin. */
    @POST
    @Confirmed
    @Path("/back")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<SiteVersions.Status> back(@NotNull @Valid final TemplateSaveDto dto) {
        // runs to its end when the tab is closed, as going online
        final Uni<String> back = Uninterrupted.of(this.siteVersions.back(dto.name().strip()).call(this.siteGenerator::generate));
        return back.chain(() -> this.siteVersions.status());
    }
}
