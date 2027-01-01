package de.cayu.cms.core.content.boundary;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.area.boundary.InArea;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.Uninterrupted;
import de.cayu.cms.core.content.control.PageRevisions;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.review.control.ReviewMail;
import de.cayu.cms.core.review.control.ReviewService;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Admin API for pages and blog posts. Access control follows with the login (phase 3).
 */
@Path("/api/admin/pages")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class PageAdminResource {

    /** The address of each language view of a saved version. */
    private static Map<String, String> slugsOf(final RevisionDto revision) {
        final Map<String, String> slugs = new HashMap<>();
        revision.translations().properties().forEach(view -> slugs.put(view.getKey(), view.getValue().path(PageRevision.SLUG).stringValue(null)));
        return slugs;
    }

    @Inject
    PageService pageService;

    @Inject
    FooterService footerService;

    @Inject
    PageRevisions pageRevisions;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    AreaService areaService;

    @Inject
    SecurityIdentity identity;

    @Inject
    ReviewService reviewService;

    @Inject
    ReviewMail reviewMail;

    @Inject
    SiteSettingsService siteSettingsService;

    @GET
    public Uni<List<PageSummaryDto>> getAll(@QueryParam("type") final PageType type) {
        // people with areas see only the pages of their areas
        final Uni<List<PageSummaryDto>> pages = this.pageService.findAll(type);
        return pages.flatMap(all -> this.areaService.visible(this.identity, all));
    }

    @GET
    @InArea
    @Path("/{id}")
    public Uni<PageDto> getById(@PathParam("id") final UUID id) {
        return this.pageService.findById(id);
    }

    @POST
    public Uni<Response> create(@NotNull @Valid final PageCreateDto dto) {
        // with areas: only below a page of the area, and into the menu there
        return this.areaService.create(this.identity, dto)
                .map(created -> Response.status(Response.Status.CREATED).entity(created).build());
    }

    @PUT
    @InArea
    @Path("/{id}")
    public Uni<PageDto> update(@PathParam("id") final UUID id, @NotNull @Valid final PageUpdateDto dto) {
        // address, date and removed language views of a published page are live immediately → rebuild; with the four-eyes principle only reviewers
        final Map<String, String> slugs = new HashMap<>();
        dto.translations().forEach((view, translation) -> slugs.put(view, translation.slug()));
        final Uni<Void> allowed = this.reviewService.requireNoLiveChange(this.identity, id, slugs, dto.postDate());
        return allowed
                .flatMap(_ -> this.pageService.update(id, dto))
                .call(page -> page.status() == PageStatus.PUBLISHED ? this.siteGenerator.generate() : Uni.createFrom().voidItem());
    }

    /** Ids of the pages that link to this one — shown before deleting it. */
    @GET
    @InArea
    @Path("/{id}/linked-from")
    public Uni<List<UUID>> getLinkedFrom(@PathParam("id") final UUID id) {
        return this.pageService.findLinkingTo(id);
    }

    /** Whether the footer leads to this page (a link or a legal page of it) — shown before deleting it, like the pages above. */
    @GET
    @InArea
    @Path("/{id}/in-footer")
    public Uni<Boolean> getInFooter(@PathParam("id") final UUID id) {
        return this.footerService.linksTo(id);
    }

    @DELETE
    @Path("/{id}")
    public Uni<Response> delete(@PathParam("id") final UUID id) {
        // with areas: a page within the area, not the one at its top
        final Uni<Void> deletable = this.areaService.requireDeletable(this.identity, id);
        return deletable
                .flatMap(_ -> this.reviewService.requireMayDelete(this.identity, id))
                .flatMap(_ -> this.pageService.delete(id))
                .call(this.siteGenerator::generate)
                .map(ignored -> Response.noContent().build());
    }

    @POST
    @InArea
    @Path("/{id}/publish")
    @Consumes(MediaType.WILDCARD)
    public Uni<PageDto> publish(@PathParam("id") final UUID id) {
        // with the four-eyes principle: reviewers, and not their own change (admins may)
        final Uni<Void> allowed = this.reviewService.requireMayPublish(this.identity, id);
        return allowed
                .flatMap(_ -> this.pageService.publish(id))
                .call(_ -> this.reviewService.published(id).flatMap(this::generatedAndTold));
    }

    /**
     * The website made anew, then the mail to who had handed the page in ({@code event}, null: nobody had). The review is over before: the page is
     * published, also when the website cannot be made just now — it would wait for ever otherwise. The mail says "online", so it goes last.
     */
    private Uni<Void> generatedAndTold(final ReviewService.Event event) {
        return this.siteGenerator.generate().chain(() -> this.reviewMail.published(event));
    }

    /** The changes since publishing dropped — the website stays as it is, so nothing is generated. */
    @POST
    @InArea
    @Path("/{id}/discard")
    @Consumes(MediaType.WILDCARD)
    public Uni<PageDto> discard(@PathParam("id") final UUID id) {
        return this.pageService.discard(id);
    }

    @POST
    @InArea
    @Path("/{id}/unpublish")
    @Consumes(MediaType.WILDCARD)
    public Uni<PageDto> unpublish(@PathParam("id") final UUID id) {
        final Uni<Void> allowed = this.reviewService.requireMayChangeLive(this.identity);
        return allowed
                .flatMap(_ -> this.pageService.unpublish(id))
                .call(this.siteGenerator::generate);
    }

    /** The draft in one language view as the editor shows it (real theme + edit markers). */
    @GET
    @InArea
    @Path("/{id}/preview")
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> preview(@PathParam("id") final UUID id, @QueryParam("view") final String view) {
        // the editor reloads its preview after every change and the browser drops the one before: its lookups finish all the same
        final Uni<Void> required = this.pageService.requireView(id, view);
        final Uni<Void> checked = Uninterrupted.of(required);
        return checked
                .flatMap(ignored -> this.draftPreview(id, view))
                .onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<String> draftPreview(final UUID id, final String view) {
        final Uni<String> made = this.siteGenerator.preview(id, view);
        return Uninterrupted.of(made);
    }

    /** The draft in one language view as the website will show it — the design preview, which has no editor around it. */
    @GET
    @InArea
    @Path("/{id}/preview/website")
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> previewAsOnWebsite(@PathParam("id") final UUID id, @QueryParam("view") final String view) {
        final Uni<Void> required = this.pageService.requireView(id, view);
        final Uni<Void> checked = Uninterrupted.of(required);
        return checked
                .flatMap(ignored -> this.websitePreview(id, view))
                .onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<String> websitePreview(final UUID id, final String view) {
        final Uni<String> made = this.siteGenerator.previewAsOnWebsite(id, view);
        return Uninterrupted.of(made);
    }

    /** The same with a design that is only tried out on the design page (admins, like saving it) — nothing is saved. */
    @POST
    @InArea
    @Path("/{id}/preview/website")
    @Produces(MediaType.TEXT_HTML)
    @RolesAllowed(Role.ADMIN_NAME)
    public Uni<String> previewWithDesign(@PathParam("id") final UUID id, @QueryParam("view") final String view, @NotNull @Valid final DesignDto given) {
        final DesignDto design = this.siteSettingsService.checkedDesign(given);
        final Uni<Void> required = this.pageService.requireView(id, view);
        final Uni<Void> checked = Uninterrupted.of(required);
        return checked
                .flatMap(ignored -> this.designPreview(id, view, design))
                .onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<String> designPreview(final UUID id, final String view, final DesignDto design) {
        final Uni<String> made = this.siteGenerator.previewWithDesign(id, view, design);
        return Uninterrupted.of(made);
    }

    @GET
    @InArea
    @Path("/{id}/revisions")
    public Uni<List<RevisionSummaryDto>> getRevisions(@PathParam("id") final UUID id) {
        return this.pageRevisions.findRevisions(id);
    }

    @GET
    @InArea
    @Path("/{id}/revisions/{revisionId}")
    public Uni<RevisionDto> getRevision(@PathParam("id") final UUID id, @PathParam("revisionId") final UUID revisionId) {
        return this.pageRevisions.findRevision(id, revisionId);
    }

    /** An earlier revision in one language view, as the editor shows it before restoring. */
    @GET
    @InArea
    @Path("/{id}/revisions/{revisionId}/preview")
    @Produces(MediaType.TEXT_HTML)
    public Uni<String> revisionPreview(@PathParam("id") final UUID id, @PathParam("revisionId") final UUID revisionId,
                                       @QueryParam("view") final String view) {
        final Uni<String> made = this.siteGenerator.revisionPreview(id, revisionId, view);
        final Uni<String> shown = Uninterrupted.of(made);
        return shown.onItem().ifNull().failWith(NotFoundException::new);
    }

    @POST
    @InArea
    @Path("/{id}/revisions/{revisionId}/restore")
    @Consumes(MediaType.WILDCARD)
    public Uni<PageDto> restore(@PathParam("id") final UUID id, @PathParam("revisionId") final UUID revisionId) {
        // a restored revision may remove a language view of a published page → rebuild; with the four-eyes principle only reviewers
        final Uni<RevisionDto> revision = this.pageRevisions.findRevision(id, revisionId);
        return revision
                .call(found -> this.reviewService.requireNoLiveChange(this.identity, id, slugsOf(found), null))
                .flatMap(_ -> this.pageService.restore(id, revisionId))
                .call(page -> page.status() == PageStatus.PUBLISHED ? this.siteGenerator.generate() : Uni.createFrom().voidItem());
    }
}
