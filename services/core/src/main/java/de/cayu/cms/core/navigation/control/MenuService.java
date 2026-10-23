package de.cayu.cms.core.navigation.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Menus are saved as a whole (order = list order) — simple for the editor's drag and drop.
 */
@ApplicationScoped
public class MenuService {

    static final int MAX_ITEMS = 30;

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
        if (items.size() > MAX_ITEMS) {
            throw ApiErrors.badRequest("menu.tooManyItems");
        }
        return this.siteSettingsService.languages()
                .invoke(languages -> items.forEach(item -> this.check(item, languages)))
                .flatMap(languages -> Multi.createFrom().iterable(items)
                        .onItem().transformToUniAndConcatenate(this::pageOf)
                        .collect().asList())
                .flatMap(pages -> this.menuItemRepository.delete("menu", menu)
                        .flatMap(deleted -> this.menuItemRepository.flush())
                        .flatMap(ignored -> {
                            final List<MenuItem> entities = new ArrayList<>();
                            for (int i = 0; i < items.size(); i++) {
                                final MenuItem entity = new MenuItem();
                                entity.setMenu(menu);
                                entity.setPosition(i);
                                entity.setLabels(this.objectMapper.valueToTree(this.stripped(items.get(i).labels())));
                                entity.setPage(pages.get(i).orElse(null));
                                entity.setUrl(items.get(i).url() != null ? items.get(i).url().strip() : null);
                                entities.add(entity);
                            }
                            return this.menuItemRepository.persist(entities);
                        }))
                .call(() -> this.auditService.record(AuditAction.UPDATED, "Menu", menu.name()))
                .replaceWith(items);
    }

    private void check(final MenuItemDto item, final SiteLanguages languages) {
        if ((item.pageId() == null) == (item.url() == null)) {
            throw ApiErrors.badRequest("menu.pageOrUrl");
        }
        if (item.url() != null && !Urls.isSafe(item.url())) {
            throw ApiErrors.badRequest("menu.unsafeUrl");
        }
        if (!languages.views().containsAll(item.labels().keySet())) {
            throw ApiErrors.badRequest("menu.languageNotEnabled");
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
        return new MenuItemDto(labels, item.getPage() != null ? item.getPage().getId() : null, item.getUrl());
    }
}
