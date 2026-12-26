package de.cayu.cms.core.navigation.control;

import tools.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Menus are saved as a whole (order = list order) — simple for the editor's drag and drop. An entry of level 1 belongs
 * to the main entry before it, one of level 2 to the entry of level 1 before it (main menu only, three levels).
 */
@ApplicationScoped
public class MenuService {

    /**
     * The main entries of the main menu stand side by side at the top of every page — more than this does not fit and is
     * hard to find one's way in. Sub entries are up to the people of the website.
     */
    public static final int MAX_MAIN_ENTRIES = 15;
    /** All entries of the main menu together, sub entries included: only against huge requests — no real menu gets here. */
    static final int MAX_MAIN_MENU_ITEMS = 300;
    /** The footer: links side by side, without sub entries. */
    public static final int MAX_FOOTER_ITEMS = 30;
    /** A sub entry without an entry above it, or a footer entry below another. */
    private static final String SUB_WITHOUT_MAIN = "menu.subWithoutMain";
    /** The highest number in the error ({@code {{max}}}). */
    private static final String MAX = "max";

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithTransaction
    public Uni<List<MenuItemDto>> find(final Menu menu) {
        return this.menuItemRepository.findByMenu(menu).map(this::toDtos);
    }

    /** In order; the level of each entry from its parent (stored before it, as the list was saved in order). */
    private List<MenuItemDto> toDtos(final List<MenuItem> items) {
        final Map<UUID, Integer> levels = new HashMap<>();
        final List<MenuItemDto> dtos = new ArrayList<>();
        for (final MenuItem item : items) {
            final Integer parent = item.getParentId() == null ? null : levels.get(item.getParentId());
            final int level = parent == null ? 0 : Math.min(parent + 1, MenuItemDto.DEEPEST);
            levels.put(item.getId(), level);
            dtos.add(this.toDto(item, level));
        }
        return dtos;
    }

    /** The menu as given in place of the one stored; answers with it as stored (labels and addresses stripped). */
    @WithTransaction
    public Uni<List<MenuItemDto>> replace(final Menu menu, final List<MenuItemDto> items) {
        checkShape(menu, items);
        final Uni<Void> languagesChecked = this.checkLanguages(menu, items);
        return languagesChecked
                .flatMap(_ -> this.pagesOf(items))
                .flatMap(pages -> this.stored(menu, items, pages))
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.MENU, menu.name()))
                .invoke(() -> Log.infof("menu %s saved: %d entries", menu, items.size()))
                .flatMap(_ -> this.find(menu));
    }

    /** How many entries, how deep and where buttons may be — refused before anything is read or written. */
    static void checkShape(final Menu menu, final List<MenuItemDto> items) {
        final int maxItems = switch (menu) {
            case MAIN -> MAX_MAIN_MENU_ITEMS;
            case FOOTER -> MAX_FOOTER_ITEMS;
        };
        if (items.size() > maxItems) {
            throw ApiErrors.badRequest("menu.tooManyItems", Map.of(MAX, String.valueOf(maxItems)));
        }
        // also for a menu that comes from a file: only a request of the admin is checked by the annotations of the DTO
        if (items.stream().anyMatch(item -> item.level() < 0 || item.level() > MenuItemDto.DEEPEST)) {
            throw ApiErrors.badRequest("menu.unknownLevel");
        }
        final long mainEntries = items.stream().filter(item -> item.level() == 0).count();
        if (menu == Menu.MAIN && mainEntries > MAX_MAIN_ENTRIES) {
            throw ApiErrors.badRequest("menu.tooManyMainEntries", Map.of(MAX, String.valueOf(MAX_MAIN_ENTRIES)));
        }
        if (menu != Menu.MAIN && items.stream().anyMatch(item -> item.level() > 0)) {
            throw ApiErrors.badRequest(SUB_WITHOUT_MAIN);
        }
        // each entry at most one level below the one before it: a sub entry needs an entry above it
        int before = -1;
        for (final MenuItemDto item : items) {
            if (item.level() > before + 1) {
                throw ApiErrors.badRequest(SUB_WITHOUT_MAIN);
            }
            before = item.level();
        }
        // a button only among the main entries of the main menu
        if (items.stream().anyMatch(item -> item.button() && (menu != Menu.MAIN || item.level() > 0))) {
            throw ApiErrors.badRequest("menu.buttonOnlyMain");
        }
    }

    /** Labels in a language switched off stay with the menu (switched on again, they are back) — new ones need it on. */
    private Uni<Void> checkLanguages(final Menu menu, final List<MenuItemDto> items) {
        final Uni<Set<String>> stored = this.menuItemRepository.findByMenu(menu).map(this::labelViews);
        return stored.flatMap(views -> this.siteSettingsService.languages().invoke(languages -> {
            final Set<String> allowed = new HashSet<>(languages.views());
            allowed.addAll(views);
            items.forEach(item -> this.check(item, allowed));
        })).replaceWithVoid();
    }

    /** The page of each entry, in their order — one after another in the one session. */
    private Uni<List<Optional<Page>>> pagesOf(final List<MenuItemDto> items) {
        return Multi.createFrom().iterable(items)
                .onItem().transformToUniAndConcatenate(this::pageOf)
                .collect().asList();
    }

    /** The menu as given in place of the one stored. */
    private Uni<Void> stored(final Menu menu, final List<MenuItemDto> items, final List<Optional<Page>> pages) {
        final List<MenuItem> entities = this.entities(menu, items, pages);
        return this.menuItemRepository.deleteByMenu(menu)
                .flatMap(_ -> this.menuItemRepository.flush())
                // an empty menu: nothing to insert (persisting an empty list fails)
                .flatMap(_ -> entities.isEmpty() ? Uni.createFrom().voidItem() : this.menuItemRepository.persist(entities));
    }

    private List<MenuItem> entities(final Menu menu, final List<MenuItemDto> items, final List<Optional<Page>> pages) {
        final List<MenuItem> entities = new ArrayList<>();
        final MenuLevels<UUID> levels = new MenuLevels<>();
        for (int index = 0; index < items.size(); index++) {
            final MenuItemDto item = items.get(index);
            final MenuItem entity = new MenuItem();
            // ids up front: sub entries point to their parent within this insert
            entity.setId(UuidCreator.getTimeOrderedEpoch());
            final UUID parent = levels.add(entity.getId(), item.level());
            entity.setParentId(parent);
            entity.setMenu(menu);
            entity.setPosition(index);
            final Map<String, String> labels = this.stripped(item.labels());
            entity.setLabels(this.objectMapper.valueToTree(labels));
            entity.setPage(pages.get(index).orElse(null));
            entity.setUrl(item.url() != null ? item.url().strip() : null);
            entity.setIcon(item.icon());
            entity.setButton(item.button());
            entities.add(entity);
        }
        return entities;
    }

    /** Language views of the labels a menu has now. */
    private Set<String> labelViews(final List<MenuItem> items) {
        final Set<String> views = new HashSet<>();
        for (final MenuItem item : items) {
            if (item.getLabels() != null) {
                item.getLabels().propertyNames().iterator().forEachRemaining(views::add);
            }
        }
        return views;
    }

    private void check(final MenuItemDto item, final Set<String> allowed) {
        if ((item.pageId() == null) == (item.url() == null)) {
            throw ApiErrors.badRequest("menu.pageOrUrl");
        }
        if (item.url() != null && !Urls.isSafe(item.url())) {
            throw ApiErrors.badRequest("menu.unsafeUrl");
        }
        if (!allowed.containsAll(item.labels().keySet())) {
            throw ApiErrors.badRequest("menu.languageNotEnabled");
        }
        if (item.icon() != null && !SiteIcons.exists(item.icon())) {
            throw ApiErrors.badRequest("menu.unknownIcon");
        }
    }

    private Uni<Optional<Page>> pageOf(final MenuItemDto item) {
        if (item.pageId() == null) {
            return Uni.createFrom().item(Optional.empty());
        }
        return this.pageRepository.findById(item.pageId())
                .invoke(page -> {
                    if (page == null) {
                        throw ApiErrors.badRequest("menu.pageNotFound");
                    }
                })
                .map(Optional::of);
    }

    /**
     * The pages of these areas: each of these pages and every page below its entry in the main menu, all levels down (MenuAreas). Read from
     * the menu each time — a sub page added by an admin belongs to the area at once.
     */
    @WithSession
    public Uni<Set<UUID>> pagesInAreas(final Set<UUID> areaPages) {
        final Uni<List<MenuItem>> items = this.menuItemRepository.findByMenu(Menu.MAIN);
        return items.map(found -> MenuAreas.pagesBelow(this.toDtos(found), areaPages));
    }

    /**
     * A new page of an area into the main menu, as the last entry below the first entry of {@code parentPage} — so it belongs to the area
     * at once. Labels: the page's titles. Within the transaction of whoever creates the page.
     */
    @WithTransaction
    public Uni<Void> appendBelow(final UUID parentPage, final UUID page, final Map<String, String> labels) {
        final Uni<List<MenuItem>> stored = this.menuItemRepository.findByMenu(Menu.MAIN);
        return stored.flatMap(found -> {
            final List<MenuItemDto> items = new ArrayList<>(this.toDtos(found));
            final int at = MenuAreas.insertBelow(items, parentPage, new MenuItemDto(this.labelsOf(labels), page, null, 0, null, false));
            if (at < 0) {
                // the area's page is no longer in the menu, or already on the deepest level
                return Uni.createFrom().failure(ApiErrors.badRequest("area.noRoomBelow"));
            }
            checkShape(Menu.MAIN, items);
            return this.pagesOf(items).flatMap(pages -> this.stored(Menu.MAIN, items, pages));
        })
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.MENU, Menu.MAIN.name()))
                .invoke(() -> Log.infof("menu MAIN: page %s added below page %s (area)", page, parentPage));
    }

    /** A menu label is shorter than a page title: cut to its length. */
    private Map<String, String> labelsOf(final Map<String, String> titles) {
        final Map<String, String> labels = new LinkedHashMap<>();
        titles.forEach((view, title) -> {
            final String stripped = title.strip();
            labels.put(view, stripped.length() <= MenuItemDto.MAX_LABEL ? stripped : stripped.substring(0, MenuItemDto.MAX_LABEL));
        });
        return labels;
    }

    private Map<String, String> stripped(final Map<String, String> labels) {
        final Map<String, String> result = new LinkedHashMap<>();
        labels.forEach((view, label) -> result.put(view, label.strip()));
        return result;
    }

    private MenuItemDto toDto(final MenuItem item, final int level) {
        final Map<String, String> labels = new LinkedHashMap<>();
        item.getLabels().properties().forEach(entry -> labels.put(entry.getKey(), entry.getValue().asString()));
        return new MenuItemDto(labels, item.getPage() != null ? item.getPage().getId() : null, item.getUrl(),
                level, item.getIcon(), item.isButton());
    }
}
