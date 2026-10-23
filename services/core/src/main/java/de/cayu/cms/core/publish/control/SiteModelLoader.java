package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.navigation.control.MenuItemRepository;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;
import de.cayu.cms.core.publish.control.SiteModel.MenuLink;
import de.cayu.cms.core.publish.control.SiteModel.PublishedPage;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Objects;

/**
 * Loads the published state of the site into a detached {@link SiteModel}.
 *
 * <p>Settings used: {@code site = {"name": "...", "defaultLanguage": "de"}} and
 * {@code homePage = {"pageId": "..."}}.</p>
 */
@ApplicationScoped
public class SiteModelLoader {

    static final String SETTING_SITE = "site";
    static final String SETTING_HOME_PAGE = "homePage";
    private static final String FALLBACK_NAME = "CaYu CMS";
    private static final String FALLBACK_LANGUAGE = "de";

    @Inject
    PageRepository pageRepository;

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    SiteSettingRepository siteSettingRepository;

    public Uni<SiteModel> load(final long sequence) {
        return Panache.withSession(() -> this.siteSettingRepository.findById(SETTING_SITE)
                .flatMap(site -> this.siteSettingRepository.findById(SETTING_HOME_PAGE)
                        .flatMap(home -> this.pageRepository.list("status", PageStatus.PUBLISHED)
                                .flatMap(pages -> this.menuItemRepository.findByMenu(Menu.MAIN)
                                        .flatMap(main -> this.menuItemRepository.findByMenu(Menu.FOOTER)
                                                .map(footer -> this.toModel(sequence, site, home, pages, main, footer)))))));
    }

    private SiteModel toModel(final long sequence, final SiteSetting site, final SiteSetting home, final List<Page> pages,
                              final List<MenuItem> main, final List<MenuItem> footer) {
        final String name = this.text(site, "name", FALLBACK_NAME);
        final String defaultLanguage = this.text(site, "defaultLanguage", FALLBACK_LANGUAGE);
        final String homePageId = this.text(home, "pageId", null);
        final List<PublishedPage> published = pages.stream()
                .map(page -> new PublishedPage(
                        this.pathOf(page, homePageId, defaultLanguage),
                        page.getLanguage(),
                        page.getPublishedTitle(),
                        page.getPublishedDescription(),
                        page.getPublishedContent().path("blocks").deepCopy(),
                        page.getPublishedAt()))
                .toList();
        return new SiteModel(sequence, name, defaultLanguage, published,
                this.toLinks(main, homePageId, defaultLanguage), this.toLinks(footer, homePageId, defaultLanguage));
    }

    private String pathOf(final Page page, final String homePageId, final String defaultLanguage) {
        if (page.getId().toString().equals(homePageId)) {
            return SitePaths.home(page.getLanguage(), defaultLanguage);
        }
        return SitePaths.of(page, defaultLanguage);
    }

    /** Links to unpublished pages and unsafe URLs are left out. */
    private List<MenuLink> toLinks(final List<MenuItem> items, final String homePageId, final String defaultLanguage) {
        return items.stream()
                .map(item -> {
                    if (item.getPage() != null) {
                        if (item.getPage().getStatus() != PageStatus.PUBLISHED) {
                            return null;
                        }
                        return new MenuLink(item.getLabel(), this.pathOf(item.getPage(), homePageId, defaultLanguage));
                    }
                    if (!SitePaths.isSafeExternalUrl(item.getUrl())) {
                        Log.warnf("menu item %s skipped: unsafe url", item.getId());
                        return null;
                    }
                    return new MenuLink(item.getLabel(), item.getUrl().strip());
                })
                .filter(Objects::nonNull)
                .toList();
    }

    private String text(final SiteSetting setting, final String field, final String fallback) {
        if (setting == null) {
            return fallback;
        }
        final JsonNode value = setting.getValue().get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            return fallback;
        }
        return value.asText();
    }
}
