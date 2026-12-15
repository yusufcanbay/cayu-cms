package de.cayu.cms.core.editor.boundary;

import java.util.List;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.ai.boundary.AiStatusDto;
import de.cayu.cms.core.ai.control.AiSettingsService;
import de.cayu.cms.core.area.boundary.InArea;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.event.boundary.EventCategoryDto;
import de.cayu.cms.core.event.boundary.EventDto;
import de.cayu.cms.core.event.control.EventCategoryService;
import de.cayu.cms.core.event.control.EventRights;
import de.cayu.cms.core.event.control.EventScope;
import de.cayu.cms.core.event.control.EventService;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.footer.boundary.FooterDto;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.review.boundary.ReviewDto;
import de.cayu.cms.core.review.control.ReviewService;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * What the editor needs to open a page, in one request instead of some twenty (ticket #47): on a server further away each request costs its way there and
 * back, not the reading. Always read fresh — nothing is kept, so nothing can be outdated. The parts are read one after the other: the reactive database
 * session of a request takes one query at a time.
 */
@Path("/api/admin/editor")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Role.ADMIN_NAME, Role.EDITOR_NAME})
public class EditorAdminResource {

    @Inject
    PageService pageService;

    @Inject
    AreaService areaService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    FormService formService;

    @Inject
    MediaService mediaService;

    @Inject
    AddressService addressService;

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    FooterService footerService;

    @Inject
    EventService eventService;

    @Inject
    EventCategoryService categoryService;

    @Inject
    EventRights eventRights;

    @Inject
    AiSettingsService aiSettingsService;

    @Inject
    ReviewService reviewService;

    @Inject
    SecurityIdentity identity;

    /** The parts as they arrive; the answer is made of them at the end. */
    private static final class Parts {
        PageDto page;
        SiteSettingsDto site;
        HomePageDto homePage;
        List<PageSummaryDto> pages;
        List<FormDto> forms;
        List<MediaDto> media;
        List<AddressDto> addresses;
        List<ExtensionBlocks.Block> extensionBlocks;
        FooterDto footer;
        List<EventDto> events;
        List<EventCategoryDto> eventCategories;
        EventScope eventScope;
        AiStatusDto ai;
        ReviewDto review;
    }

    @GET
    @InArea
    @Path("/{id}")
    public Uni<EditorDataDto> open(@PathParam("id") final UUID id) {
        final Parts parts = new Parts();
        final Uni<PageDto> page = this.pageService.findById(id);
        return page
                .onItem().ifNull().failWith(NotFoundException::new)
                .invoke(found -> parts.page = found)
                .flatMap(_ -> this.siteSettingsService.getSite()).invoke(site -> parts.site = site)
                .flatMap(_ -> this.siteSettingsService.getHomePage()).invoke(home -> parts.homePage = home)
                .flatMap(_ -> this.visiblePages()).invoke(pages -> parts.pages = pages)
                .flatMap(_ -> this.formService.findAll()).invoke(forms -> parts.forms = forms)
                .flatMap(_ -> this.mediaService.findAll()).invoke(media -> parts.media = media)
                .flatMap(_ -> this.addressService.findAll()).invoke(addresses -> parts.addresses = addresses)
                .flatMap(_ -> this.extensionBlocks.blocks()).invoke(blocks -> parts.extensionBlocks = blocks)
                .flatMap(_ -> this.footerIfAdmin()).invoke(footer -> parts.footer = footer)
                .flatMap(_ -> this.eventService.findAll(this.identity)).invoke(events -> parts.events = events)
                .flatMap(_ -> this.categoryService.findAll()).invoke(categories -> parts.eventCategories = categories)
                .flatMap(_ -> this.eventRights.of(this.identity)).invoke(scope -> parts.eventScope = scope)
                .flatMap(_ -> this.aiSettingsService.status()).invoke(ai -> parts.ai = ai)
                .flatMap(_ -> this.reviewService.of(this.identity, id)).invoke(review -> parts.review = review)
                .map(_ -> this.answer(parts));
    }

    /** The pages the person sees: with areas only those of the areas — as GET /api/admin/pages. */
    private Uni<List<PageSummaryDto>> visiblePages() {
        final Uni<List<PageSummaryDto>> all = this.pageService.findAll(null);
        return all.flatMap(pages -> this.areaService.visible(this.identity, pages));
    }

    private Uni<FooterDto> footerIfAdmin() {
        if (this.isAdmin()) {
            return this.footerService.draft();
        }
        return Uni.createFrom().nullItem();
    }

    private boolean isAdmin() {
        return this.identity.hasRole(Role.ADMIN_NAME);
    }

    private EditorDataDto answer(final Parts parts) {
        final List<ComponentSchema> components = List.copyOf(this.componentRegistry.all());
        final List<ComponentSchema> footerComponents;
        if (this.isAdmin()) {
            footerComponents = List.copyOf(this.componentRegistry.allOfFooter());
        } else {
            footerComponents = List.of();
        }
        return new EditorDataDto(parts.page, parts.site, parts.homePage, parts.pages, components, footerComponents, SiteIcons.all(), parts.forms, parts.media,
                parts.addresses, parts.extensionBlocks, parts.footer, parts.events, parts.eventCategories, parts.eventScope, parts.ai, parts.review);
    }
}
