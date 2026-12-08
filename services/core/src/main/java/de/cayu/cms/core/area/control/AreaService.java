package de.cayu.cms.core.area.control;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.UserIds;
import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.media.control.MediaUploaderRepository;
import de.cayu.cms.core.media.entity.MediaUploader;
import de.cayu.cms.core.navigation.control.MenuService;

/**
 * Rights per area (ticket #34): a person of the editorial team with areas changes only the pages of their areas — checked here on the
 * server for every request, the admin only hides what would be refused. Within the area: edit, publish, new pages (into the menu below a
 * page of the area), delete pages below the top; files: upload, change and delete only their own. Outside: nothing, and nothing of the
 * whole website (addresses, page templates, posts).
 */
@ApplicationScoped
public class AreaService {

    /** A page outside the person's areas. */
    public static final String OUTSIDE = "area.outside";
    /** Something of the whole website (addresses, page templates, posts) — not for people with areas. */
    public static final String WHOLE_SITE_ONLY = "area.wholeSiteOnly";
    /** A file someone else uploaded. */
    private static final String OWN_MEDIA_ONLY = "area.ownMediaOnly";

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    MenuService menuService;

    @Inject
    PageService pageService;

    @Inject
    MediaUploaderRepository mediaUploaderRepository;

    /** The area of the person asking — the whole website unless an editor with areas. */
    @WithSession
    public Uni<Area> of(final SecurityIdentity identity) {
        final UUID userId = UserIds.parse(identity.getPrincipal().getName());
        if (identity.hasRole(Role.ADMIN_NAME) || userId == null) {
            return Uni.createFrom().item(Area.WHOLE);
        }
        final Uni<AppUser> user = this.appUserRepository.findById(userId);
        return user.flatMap(found -> {
            if (found == null || found.getAreaPages().isEmpty()) {
                return Uni.createFrom().item(Area.WHOLE);
            }
            return this.menuService.pagesInAreas(found.getAreaPages()).map(pages -> new Area(false, Set.copyOf(found.getAreaPages()), pages));
        });
    }

    /** Refused (403) unless the page is in the person's area. */
    public Uni<Void> requirePage(final SecurityIdentity identity, final UUID page) {
        final Uni<Area> area = this.of(identity);
        return area.invoke(found -> {
            if (!found.contains(page)) {
                Log.debugf("page %s refused: outside the area of %s", page, identity.getPrincipal().getName());
                throw ApiErrors.forbidden(OUTSIDE);
            }
        }).replaceWithVoid();
    }

    /** Refused (403) for people with areas: something of the whole website. */
    public Uni<Void> requireWhole(final SecurityIdentity identity) {
        final Uni<Area> area = this.of(identity);
        return area.invoke(found -> {
            if (!found.whole()) {
                throw ApiErrors.forbidden(WHOLE_SITE_ONLY);
            }
        }).replaceWithVoid();
    }

    /** A page may go — within the area, but not the page at its top (that would remove the area itself). */
    public Uni<Void> requireDeletable(final SecurityIdentity identity, final UUID page) {
        final Uni<Area> area = this.of(identity);
        return area.invoke(found -> {
            if (!found.contains(page) || found.areaPages().contains(page)) {
                throw ApiErrors.forbidden(OUTSIDE);
            }
        }).replaceWithVoid();
    }

    /** The list of pages (or posts) the person may see in the admin: all of them, or the pages of their areas (no posts). */
    public Uni<List<PageSummaryDto>> visible(final SecurityIdentity identity, final List<PageSummaryDto> pages) {
        final Uni<Area> area = this.of(identity);
        return area.map(found -> pages.stream().filter(page -> found.contains(page.id())).toList());
    }

    /**
     * A new page: as always for the whole website; with areas only a page (no post), below a page of the area ({@code dto.areaPage()})
     * and into the menu there in the same transaction — never a page without a place in the area.
     */
    @WithTransaction
    public Uni<PageDto> create(final SecurityIdentity identity, final PageCreateDto dto) {
        final Uni<Area> area = this.of(identity);
        return area.flatMap(found -> {
            if (found.whole()) {
                return this.pageService.create(dto);
            }
            if (dto.type() != PageType.PAGE || dto.areaPage() == null || !found.contains(dto.areaPage())) {
                return Uni.createFrom().failure(ApiErrors.forbidden(OUTSIDE));
            }
            final Map<String, String> titles = new LinkedHashMap<>();
            dto.translations().forEach((view, translation) -> titles.put(view, translation.title()));
            return this.pageService.create(dto).call(page -> this.menuService.appendBelow(dto.areaPage(), page.id(), titles));
        });
    }

    /** Who uploaded a file — kept for people (not the admin token), so people with areas can change their own. */
    @WithTransaction
    public Uni<Void> uploaded(final SecurityIdentity identity, final UUID media) {
        final UUID userId = UserIds.parse(identity.getPrincipal().getName());
        if (userId == null) {
            return Uni.createFrom().voidItem();
        }
        return this.mediaUploaderRepository.persist(MediaUploader.of(media, userId)).replaceWithVoid();
    }

    /** The files the person asking may change — the admin shows the buttons only for these; the server checks with {@link #requireOwnMedia}. */
    @WithSession
    public Uni<ChangeableMedia> changeableMedia(final SecurityIdentity identity) {
        final Uni<Area> area = this.of(identity);
        return area.flatMap(found -> {
            if (found.whole()) {
                return Uni.createFrom().item(ChangeableMedia.ALL);
            }
            final UUID me = UserIds.parse(identity.getPrincipal().getName());
            final Uni<List<UUID>> own = this.mediaUploaderRepository.listMediaOf(me);
            return own.map(ids -> new ChangeableMedia(false, Set.copyOf(ids)));
        });
    }

    /** Changing or deleting a file: for people with areas only one they uploaded themselves. */
    @WithSession
    public Uni<Void> requireOwnMedia(final SecurityIdentity identity, final UUID media) {
        final Uni<Area> area = this.of(identity);
        return area.flatMap(found -> {
            if (found.whole()) {
                return Uni.createFrom().voidItem();
            }
            final UUID me = UserIds.parse(identity.getPrincipal().getName());
            return this.mediaUploaderRepository.findById(media).invoke(uploader -> {
                if (uploader == null || !Objects.equals(uploader.getUserId(), me)) {
                    throw ApiErrors.forbidden(OWN_MEDIA_ONLY);
                }
            }).replaceWithVoid();
        });
    }
}
