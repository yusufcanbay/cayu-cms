package de.cayu.cms.core.wordpress.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialLinks;

import static org.assertj.core.api.Assertions.assertThat;

/** The menus of the official WordPress theme test data, in small: which becomes the main menu, the footer, what goes. */
class WxrMenusTest {

    private static final String OLD = "https://alte-schule.de";
    private static final UUID HOME = UUID.randomUUID();
    private static final UUID ABOUT = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final Map<Long, WxrMenus.Page> PAGES = Map.of(2L, new WxrMenus.Page(HOME, "Start"), 3L, new WxrMenus.Page(ABOUT, "Über uns"),
            4L, new WxrMenus.Page(TEAM, "Team"));

    private final List<WxrExport.Item> entries = new ArrayList<>();

    private void entry(final long id, final String menu, final int order, final long parent, final String type, final long object, final String url,
                       final String title) {
        this.entries.add(new WxrExport.Item(id, "nav_menu_item", "publish", title, "", "", null, null, null, null, null,
                new WxrExport.MenuEntry(menu, order, parent, type, "page", object, url)));
    }

    /** An address of the old site names the page with WordPress id 4 ("/team/"), any other there names nothing; elsewhere: null. */
    private Long oldSitePage(final String url) {
        if (!url.startsWith(OLD)) {
            return null;
        }
        return url.endsWith("/team/") ? 4L : 0L;
    }

    private WxrMenus.Result build() {
        return WxrMenus.of(this.entries, PAGES, this::oldSitePage, "de");
    }

    @Test
    void theMenuWithTheMostPagesIsTheMainMenuTheFooterIsNamedSo() {
        // "Kurz": one page; "Hauptnavigation": three — it wins; "Footer": links elsewhere; "Extras": left out
        this.entry(10, "Kurz", 1, 0, "post_type", 2, null, "");
        this.entry(20, "Hauptnavigation", 1, 0, "post_type", 2, null, "");
        this.entry(21, "Hauptnavigation", 2, 0, "post_type", 3, null, "Wer wir sind");
        this.entry(22, "Hauptnavigation", 3, 21, "custom", 0, OLD + "/team/", "Unser Team");
        this.entry(30, "Footer", 1, 0, "custom", 0, "https://example.org/verband", "Verband");
        this.entry(40, "Extras", 1, 0, "post_type", 2, null, "Start");

        final WxrMenus.Result result = this.build();

        assertThat(result.menus().get(Menu.MAIN)).containsExactly(
                new MenuItemDto(Map.of("de", "Start"), HOME, null, 0, null, false),
                new MenuItemDto(Map.of("de", "Wer wir sind"), ABOUT, null, 0, null, false),
                new MenuItemDto(Map.of("de", "Unser Team"), TEAM, null, 1, null, false));
        assertThat(result.menus().get(Menu.FOOTER)).containsExactly(new MenuItemDto(Map.of("de", "Verband"), null, "https://example.org/verband", 0, null, false));
        assertThat(result.warnings()).contains(ImportWarning.MENU_UNKNOWN.with(Map.of(ImportWarning.MENU, "Kurz")),
                ImportWarning.MENU_UNKNOWN.with(Map.of(ImportWarning.MENU, "Extras")));
    }

    @Test
    void aHeadingLeadsToItsFirstSubEntryCategoriesGoAndDeepLevelsMoveUp() {
        this.entry(1, "Testing Menu", 1, 0, "custom", 0, "#", "Seiten");
        this.entry(2, "Testing Menu", 2, 1, "post_type", 3, null, "");
        this.entry(3, "Testing Menu", 3, 0, "taxonomy", 99, null, "Neuigkeiten");
        this.entry(4, "Testing Menu", 4, 3, "post_type", 2, null, "");
        this.entry(5, "Testing Menu", 5, 2, "post_type", 4, null, "");
        this.entry(6, "Testing Menu", 6, 5, "post_type", 2, null, "Ganz tief");
        this.entry(7, "Testing Menu", 7, 0, "custom", 0, OLD + "/kategorie/alt/", "Alte Kategorie");
        this.entry(8, "Testing Menu", 8, 0, "custom", 0, "javascript:alert(1)", "Böse");

        final List<MenuItemDto> main = this.build().menus().get(Menu.MAIN);

        assertThat(main).extracting(item -> item.labels().get("de") + " " + item.level())
                .containsExactly("Seiten 0", "Über uns 1", "Team 2", "Ganz tief 2", "Start 0");
        // the heading leads where its first sub-entry leads
        assertThat(main.getFirst().pageId()).isEqualTo(ABOUT);
        assertThat(this.build().warnings()).contains(ImportWarning.MENU_ENTRY_CATEGORY.with(Map.of(ImportWarning.ENTRY, "Neuigkeiten")),
                ImportWarning.MENU_ENTRY_NO_TARGET.with(Map.of(ImportWarning.ENTRY, "Alte Kategorie")), ImportWarning.MENU_ENTRY_NO_TARGET.with(Map.of(ImportWarning.ENTRY, "Böse")));
    }

    @Test
    void mainEntriesUpToTheLimitTheRestNamed() {
        // a menu becomes the main menu only with a page in it: the first entry
        this.entry(1, "Hauptmenü", 1, 0, "post_type", 2, null, "Punkt 1");
        for (int entry = 2; entry <= MenuService.MAX_MAIN_ENTRIES + 1; entry++) {
            this.entry(entry, "Hauptmenü", entry, 0, "custom", 0, "https://example.org/" + entry, "Punkt " + entry);
        }
        final WxrMenus.Result result = this.build();
        assertThat(result.menus().get(Menu.MAIN)).hasSize(MenuService.MAX_MAIN_ENTRIES);
        final String dropped = "Punkt " + (MenuService.MAX_MAIN_ENTRIES + 1);
        assertThat(result.warnings()).containsExactly(ImportWarning.MENU_ENTRY_TOO_MANY.with(Map.of(ImportWarning.ENTRY, dropped,
                ImportWarning.MAX, String.valueOf(MenuService.MAX_MAIN_ENTRIES))));
    }

    @Test
    void aHeadingBelowAHeadingLeadsWhereTheFirstEntryBelowBothLeads() {
        this.entry(1, "Menü", 1, 0, "custom", 0, "#", "Oben");
        this.entry(2, "Menü", 2, 1, "custom", 0, "#", "Mitte");
        this.entry(3, "Menü", 3, 2, "post_type", 4, null, "");
        assertThat(this.build().menus().get(Menu.MAIN).getFirst().pageId()).isEqualTo(TEAM);
    }

    @Test
    void aLabelUpToTheLimitLongerOnesCut() {
        final String longest = "x".repeat(MenuItemDto.MAX_LABEL);
        this.entry(1, "Menü", 1, 0, "custom", 0, "https://example.org/a", longest);
        this.entry(2, "Menü", 2, 0, "custom", 0, "https://example.org/b", longest + "y");
        // a menu becomes the main menu only with a page in it
        this.entry(3, "Menü", 3, 0, "post_type", 2, null, "");
        assertThat(this.build().menus().get(Menu.MAIN)).extracting(item -> item.labels().get("de")).containsExactly(longest, longest, "Start");
    }

    @Test
    void theSocialMenuBecomesTheSocialMediaLinksNotTheFooter() {
        // "Social Links Menu": the profiles — the platform told by the address; "Footer" stays the footer
        this.entry(50, "Social Links Menu", 2, 0, "custom", 0, "https://social.example/@schule", "Mastodon");
        this.entry(51, "Social Links Menu", 1, 0, "custom", 0, "https://www.instagram.com/schule", "Instagram");
        this.entry(52, "Social Links Menu", 3, 0, "custom", 0, "#", "Nur eine Überschrift");
        this.entry(53, "Social Links Menu", 4, 0, "post_type", 2, null, "Start");
        this.entry(60, "Footer", 1, 0, "custom", 0, "https://example.org/verband", "Verband");

        final WxrMenus.Result result = this.build();

        assertThat(result.social()).containsExactly(new SocialLinkDto("instagram", "https://www.instagram.com/schule"),
                new SocialLinkDto("mastodon", "https://social.example/@schule"));
        assertThat(result.menus().get(Menu.FOOTER)).extracting(MenuItemDto::url).containsExactly("https://example.org/verband");
        assertThat(result.warnings()).contains(ImportWarning.MENU_ENTRY_NO_TARGET.with(Map.of(ImportWarning.ENTRY, "Nur eine Überschrift")),
                ImportWarning.MENU_ENTRY_NO_TARGET.with(Map.of(ImportWarning.ENTRY, "Start")));
    }

    @Test
    void theSocialMenuKeepsAtMostTheLinksTheWebsiteTakes() {
        for (int number = 0; number <= SocialLinks.MAX_LINKS; number++) {
            this.entry(100 + number, "Social", number, 0, "custom", 0, "https://example.org/" + number, "Link " + number);
        }

        // one more than the website takes: the last stays out
        assertThat(this.build().social()).hasSize(SocialLinks.MAX_LINKS);
    }

    @Test
    void withoutASocialMenuThereAreNoLinks() {
        this.entry(60, "Footer", 1, 0, "custom", 0, "https://example.org/verband", "Verband");

        assertThat(this.build().social()).isEmpty();
    }
}
