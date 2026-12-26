package de.cayu.cms.core.wordpress.control;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;

import static org.assertj.core.api.Assertions.assertThat;

/** Menus of block themes ("wp_navigation"), as in a real export of a Twenty Twenty-Five website. */
class WxrNavigationTest {

    private static final UUID ABOUT = UUID.randomUUID();
    private static final UUID SAMPLE = UUID.randomUUID();
    private static final UUID SOON = UUID.randomUUID();

    private static WxrExport.Item item(final long id, final String type, final String status, final String title, final String content) {
        return new WxrExport.Item(id, type, status, title, "", content, null, null, null, null, null, null);
    }

    @Test
    void linksSubmenusAndThePageListBecomeMenuEntries() {
        final List<WxrExport.Item> items = List.of(
                item(31, "page", "publish", "About Us", ""),
                item(2, "page", "publish", "Sample Page", ""),
                item(39, "page", "publish", "Coming Soon", ""),
                item(100, "wp_navigation", "publish", "Navigation", """
                        <!-- wp:navigation-link {"label":"About Us","type":"page","id":31,"url":"https://alt.example/about-us/","kind":"post-type"} /-->
                        <!-- wp:navigation-submenu {"label":"Full Page Patterns","url":"","kind":"custom"} -->
                        <!-- wp:navigation-link {"label":"Coming Soon Page","type":"page","id":39,"kind":"post-type"} /-->
                        <!-- /wp:navigation-submenu -->
                        <!-- wp:navigation-link {"label":"Verband","url":"https://example.org/verband","kind":"custom"} /-->"""),
                item(101, "wp_navigation", "publish", "Navigation", "<!-- wp:page-list /-->"),
                item(102, "wp_navigation", "draft", "Footer navigation", "<!-- wp:navigation-link {\"label\":\"Shop\",\"url\":\"#\"} /-->"));

        final List<WxrExport.Item> entries = WxrNavigation.entries(items);
        final WxrMenus.Result menus = WxrMenus.of(entries, Map.of(31L, new WxrMenus.Page(ABOUT, "About Us"), 2L, new WxrMenus.Page(SAMPLE, "Sample Page"),
                39L, new WxrMenus.Page(SOON, "Coming Soon")), url -> null, "de");

        // the page list (all three pages) is the menu with the most pages; the draft never counts
        assertThat(entries).extracting(entry -> entry.menuEntry().menu()).doesNotContain("Footer navigation");
        assertThat(menus.menus().get(Menu.MAIN)).extracting(MenuItemDto::pageId).containsExactly(ABOUT, SAMPLE, SOON);
        assertThat(menus.warnings()).contains(ImportWarning.MENU_UNKNOWN.with(Map.of(ImportWarning.MENU, "Navigation")));
    }

    @Test
    void aSubmenuKeepsItsEntriesBelowIt() {
        final List<WxrExport.Item> items = List.of(item(39, "page", "publish", "Coming Soon", ""),
                item(100, "wp_navigation", "publish", "Hauptmenü", """
                        <!-- wp:navigation-submenu {"label":"Vorlagen","url":"","kind":"custom"} -->
                        <!-- wp:navigation-link {"label":"Weekly &amp; Flexi","type":"page","id":39,"kind":"post-type"} /-->
                        <!-- /wp:navigation-submenu -->
                        <!-- wp:navigation-link {"label":"Kaputt" /-->"""));

        final WxrMenus.Result menus = WxrMenus.of(WxrNavigation.entries(items), Map.of(39L, new WxrMenus.Page(SOON, "Coming Soon")), url -> null, "de");

        assertThat(menus.menus().get(Menu.MAIN)).extracting(item -> item.labels().get("de") + " " + item.level())
                .containsExactly("Vorlagen 0", "Weekly & Flexi 1");
    }

    @Test
    void menusWithoutATitleGetANameEach() {
        final String link = "<!-- wp:navigation-link {\"label\":\"Verband\",\"url\":\"https://example.org\",\"kind\":\"custom\"} /-->";
        final List<WxrExport.Item> items = List.of(item(100, "wp_navigation", "publish", "", link), item(101, "wp_navigation", "publish", "", link));

        assertThat(WxrNavigation.entries(items)).extracting(entry -> entry.menuEntry().menu()).containsExactly("wp_navigation", "wp_navigation (2)");
    }
}
