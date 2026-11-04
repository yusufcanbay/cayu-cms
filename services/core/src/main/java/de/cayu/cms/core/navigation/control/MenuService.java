package de.cayu.cms.core.navigation.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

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
 * Menus are saved as a whole (order = list order) — simple for the editor's drag and drop. A sub entry belongs to the
 * main entry before it (main menu only, one level).
 */
@ApplicationScoped
public class MenuService {

    /**
     * The main entries of the main menu stand side by side at the top of every page — more than this does not fit and is
     * hard to find one's way in. Sub entries are up to the people of the website.
     */
    static final int MAX_MAIN_ENTRIES = 15;
    /** All entries of the main menu together, sub entries included: only against huge requests — no real menu gets here. */
    static final int MAX_MAIN_MENU_ITEMS = 300;
    /** The footer: links side by side, without sub entries. */
    static final int MAX_FOOTER_ITEMS = 30;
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
        return this.menuItemRepository.findByMenu(menu).map(items -> items.stream().map(this::toDto).toList());
    }

    @WithTransaction
    public Uni<List<MenuItemDto>> replace(final Menu menu, final List<MenuItemDto> items) {
        final int maxItems = menu == Menu.MAIN ? MAX_MAIN_MENU_ITEMS : MAX_FOOTER_ITEMS;
        if (items.size() > maxItems) {
            throw ApiErrors.badRequest("menu.tooManyItems", Map.of(MAX, String.valueOf(maxItems)));
        }
        final long mainEntries = items.stream().filter(item -> !item.sub()).count();
        if (menu == Menu.MAIN && mainEntries > MAX_MAIN_ENTRIES) {
            throw ApiErrors.badRequest("menu.tooManyMainEntries", Map.of(MAX, String.valueOf(MAX_MAIN_ENTRIES)));
        }
        if (!items.isEmpty() && items.getFirst().sub() || menu != Menu.MAIN && items.stream().anyMatch(MenuItemDto::sub)) {
            throw ApiErrors.badRequest("menu.subWithoutMain");
        }
        // a button only among the main entries of the main menu
        if (items.stream().anyMatch(item -> item.button() && (menu != Menu.MAIN || item.sub()))) {
            throw ApiErrors.badRequest("menu.buttonOnlyMain");
        }
        // labels in a language switched off stay with the menu (switched on again, they are back) — new ones need it on
        final Uni<Set<String>> stored = this.menuItemRepository.findByMenu(menu).map(this::labelViews);
        return stored.flatMap(views -> this.siteSettingsService.languages().invoke(languages -> {
                    final Set<String> allowed = new HashSet<>(languages.views());
                    allowed.addAll(views);
                    items.forEach(item -> this.check(item, allowed));
                }))
                .flatMap(_ -> Multi.createFrom().iterable(items)
                        .onItem().transformToUniAndConcatenate(this::pageOf)
                        .collect().asList())
                .flatMap(pages -> this.menuItemRepository.deleteByMenu(menu)
                        .flatMap(_ -> this.menuItemRepository.flush())
                        .flatMap(ignored -> {
                            final List<MenuItem> entities = new ArrayList<>();
                            UUID main = null;
                            for (int index = 0; index < items.size(); index++) {
                                final MenuItem entity = new MenuItem();
                                // ids up front: sub entries point to their main entry within this insert
                                entity.setId(UuidCreator.getTimeOrderedEpoch());
                                if (items.get(index).sub()) {
                                    entity.setParentId(main);
                                } else {
                                    main = entity.getId();
                                }
                                entity.setMenu(menu);
                                entity.setPosition(index);
                                entity.setLabels(this.objectMapper.valueToTree(this.stripped(items.get(index).labels())));
                                entity.setPage(pages.get(index).orElse(null));
                                entity.setUrl(items.get(index).url() != null ? items.get(index).url().strip() : null);
                                entity.setIcon(items.get(index).icon());
                                entity.setButton(items.get(index).button());
                                entities.add(entity);
                            }
                            // an empty menu: nothing to insert (persisting an empty list fails)
                            return entities.isEmpty() ? Uni.createFrom().voidItem() : this.menuItemRepository.persist(entities);
                        }))
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.MENU, menu.name()))
                .invoke(() -> Log.infof("menu %s saved: %d entries", menu, items.size()))
                .replaceWith(items);
    }

    /** Language views of the labels a menu has now. */
    private Set<String> labelViews(final List<MenuItem> items) {
        final Set<String> views = new HashSet<>();
        for (final MenuItem item : items) {
            if (item.getLabels() != null) {
                item.getLabels().fieldNames().forEachRemaining(views::add);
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

    private Map<String, String> stripped(final Map<String, String> labels) {
        final Map<String, String> result = new LinkedHashMap<>();
        labels.forEach((view, label) -> result.put(view, label.strip()));
        return result;
    }

    private MenuItemDto toDto(final MenuItem item) {
        final Map<String, String> labels = new LinkedHashMap<>();
        item.getLabels().properties().forEach(entry -> labels.put(entry.getKey(), entry.getValue().asText()));
        return new MenuItemDto(labels, item.getPage() != null ? item.getPage().getId() : null, item.getUrl(),
                item.getParentId() != null, item.getIcon(), item.isButton());
    }
}
