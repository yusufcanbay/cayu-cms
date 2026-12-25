package de.cayu.cms.core.review.boundary;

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
import jakarta.ws.rs.core.MediaType;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.boundary.InArea;
import de.cayu.cms.core.area.control.Area;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.review.control.ReviewMail;
import de.cayu.cms.core.review.control.ReviewService;
import de.cayu.cms.core.review.control.ReviewSettings;

/** The four-eyes principle (ticket #8): hand a page in, refuse it with a reason, and the switch (admins only). */
@Path("/api/admin/review")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class ReviewAdminResource {

    @Inject
    ReviewService reviewService;

    @Inject
    ReviewSettings reviewSettings;

    @Inject
    ReviewMail reviewMail;

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    /** A refusal: why (shown at the page and mailed to who handed it in). */
    public record RejectDto(@NotNull String reason) {
    }

    /** The switch. */
    public record SwitchDto(Boolean enabled) {

        /** Left out: off — Jackson 3 refuses a missing primitive, so this is a wrapper, never null after this. */
        public SwitchDto {
            enabled = Boolean.TRUE.equals(enabled);
        }
    }

    /** The waiting pages the person asking may change. */
    @GET
    public Uni<ReviewOverviewDto> overview() {
        final Uni<Area> area = this.areaService.of(this.identity);
        return area.flatMap(found -> this.reviewService.overview(this.identity).map(overview -> overview.in(found)));
    }

    @GET
    @InArea
    @Path("/pages/{id}")
    public Uni<ReviewDto> ofPage(@PathParam("id") final UUID id) {
        return this.reviewService.of(this.identity, id);
    }

    @POST
    @InArea
    @Path("/pages/{id}/submit")
    @Consumes(MediaType.WILDCARD)
    public Uni<ReviewDto> submit(@PathParam("id") final UUID id) {
        final Uni<ReviewService.Event> submitted = this.reviewService.submit(this.identity, id);
        return submitted
                // after the transaction: the reviewers hear only of what is saved
                .call(this.reviewMail::submitted)
                .flatMap(_ -> this.reviewService.of(this.identity, id));
    }

    @POST
    @InArea
    @Path("/pages/{id}/reject")
    public Uni<ReviewDto> reject(@PathParam("id") final UUID id, @NotNull @Valid final RejectDto dto) {
        final Uni<ReviewService.Event> rejected = this.reviewService.reject(this.identity, id, dto.reason());
        return rejected
                .call(this.reviewMail::rejected)
                .flatMap(_ -> this.reviewService.of(this.identity, id));
    }

    @GET
    @Path("/settings")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<SwitchDto> getSettings() {
        return this.reviewSettings.enabled().map(SwitchDto::new);
    }

    @PUT
    @Path("/settings")
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<SwitchDto> saveSettings(@NotNull final SwitchDto dto) {
        return this.reviewSettings.save(dto.enabled()).map(SwitchDto::new);
    }
}
