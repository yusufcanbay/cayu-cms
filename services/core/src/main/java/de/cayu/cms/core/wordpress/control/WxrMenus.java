package de.cayu.cms.core.wordpress.control;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.jsoup.parser.Parser;

import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialPlatforms;
import de.cayu.cms.core.wordpress.boundary.ImportWarningDto;

/**
 * The menus of a WordPress export as CaYu has them: a main menu and a footer. WordPress has any number of menus and does not say in the export which
 * one a theme shows where — the main menu is the one with the most pages and posts that came along, the footer one whose name says so ("Footer",
 * "Fußzeile" …). A menu named "Social" holds the links to the profiles: they become the website's social media links (ticket #28), the platform
 * told by the address. An entry points to a page or post that came along, or to an address elsewhere; a WordPress "#" entry (only a heading
 * above its sub-entries) leads to its first sub-entry; a category (CaYu has none) goes, its sub-entries move up. More than three levels move up to the
 * third. Pure — the import decides whether a menu is used (only into an empty one).
 */
final class WxrMenus {

    /**
     * A name of a menu meant for the bottom of the page. "Footer" ✓, "Fußzeile" ✓, "Rechtliches" ✓, "Hauptmenü" ✗, "Primary" ✗, "Social menu" ✗ (see
     * {@link #SOCIAL}).
     */
    private static final Pattern FOOTER = Pattern.compile("footer|fu(ß|ss)|legal|rechtlich|bottom|unten");
    /** A name of a menu with the links to the profiles. "Social" ✓, "Social Links Menu" ✓, "Soziale Medien" ✓, "Footer" ✗, "Primary" ✗. */
    private static final Pattern SOCIAL = Pattern.compile("social|sozial");

    private static final String POST_TYPE = "post_type";
    private static final String CUSTOM = "custom";

    /** A page or post that came along: its id here and its title. */
    record Page(UUID id, String title) {
    }

    /** The menus to use, the social media links (empty without a menu of them), and what was left out. */
    record Result(Map<Menu, List<MenuItemDto>> menus, List<SocialLinkDto> social, List<ImportWarningDto> warnings) {
    }

    /** Where an entry leads: a page here or an address elsewhere; both null: nowhere. */
    private record Target(UUID pageId, String url, String title) {

        boolean exists() {
            return this.pageId != null || this.url != null;
        }
    }

    private final Map<Long, Page> pages;
    private final Function<String, Long> oldSitePage;
    private final String language;
    private final List<ImportWarningDto> warnings = new ArrayList<>();

    /**
     * @param pages       WordPress id of a page or post → what it became here
     * @param oldSitePage an address → the WordPress id of the page or post of the old site it names; 0: of the old site, but nothing that came along;
     *                    null: elsewhere
     */
    private WxrMenus(final Map<Long, Page> pages, final Function<String, Long> oldSitePage, final String language) {
        this.pages = pages;
        this.oldSitePage = oldSitePage;
        this.language = language;
    }

    static Result of(final List<WxrExport.Item> entries, final Map<Long, Page> pages, final Function<String, Long> oldSitePage, final String language) {
        final WxrMenus menus = new WxrMenus(pages, oldSitePage, language);
        return menus.build(entries);
    }

    private Result build(final List<WxrExport.Item> entries) {
        final Map<String, List<WxrExport.Item>> byMenu = new LinkedHashMap<>();
        entries.stream().filter(WxrExport.Item::isMenuEntry)
                .forEach(entry -> byMenu.computeIfAbsent(entry.menuEntry().menu(), _ -> new ArrayList<>()).add(entry));
        String footer = null;
        String social = null;
        for (final String name : byMenu.keySet()) {
            final String lower = name.toLowerCase(Locale.ROOT);
            if (social == null && SOCIAL.matcher(lower).find()) {
                social = name;
            } else if (footer == null && FOOTER.matcher(lower).find()) {
                footer = name;
            }
        }
        // the main menu: of those that fit (at most MAX_MAIN_ENTRIES main entries), the one with the most pages — else the one with the most pages
        String main = null;
        long most = 0;
        boolean fits = false;
        for (final Map.Entry<String, List<WxrExport.Item>> menu : byMenu.entrySet()) {
            if (menu.getKey().equals(footer) || menu.getKey().equals(social)) {
                continue;
            }
            final long usable = menu.getValue().stream().filter(entry -> this.target(entry).pageId() != null).count();
            final boolean fitting = this.trial(menu.getValue()) <= MenuService.MAX_MAIN_ENTRIES;
            if (usable > 0 && (fitting && !fits || fitting == fits && usable > most)) {
                main = menu.getKey();
                most = usable;
                fits = fitting;
            }
        }
        final Map<Menu, List<MenuItemDto>> menus = new EnumMap<>(Menu.class);
        List<SocialLinkDto> links = List.of();
        for (final Map.Entry<String, List<WxrExport.Item>> menu : byMenu.entrySet()) {
            if (menu.getKey().equals(social)) {
                links = this.social(menu.getValue());
            } else if (menu.getKey().equals(main)) {
                menus.put(Menu.MAIN, this.limited(this.items(menu.getValue(), MenuItemDto.DEEPEST)));
            } else if (menu.getKey().equals(footer)) {
                // the footer is one row
                menus.put(Menu.FOOTER, this.items(menu.getValue(), 0));
            } else {
                this.warnings.add(ImportWarning.MENU_UNKNOWN.with(Map.of(ImportWarning.MENU, menu.getKey())));
            }
        }
        return new Result(menus, links, this.warnings);
    }

    /** The links of the social menu in their order, each with the platform its address tells — an entry that is no web address is named in the report. */
    private List<SocialLinkDto> social(final List<WxrExport.Item> entries) {
        final List<WxrExport.Item> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(entry -> entry.menuEntry().order()));
        final List<SocialLinkDto> links = new ArrayList<>();
        for (final WxrExport.Item entry : sorted) {
            final String url = entry.menuEntry().url() == null ? "" : entry.menuEntry().url().strip();
            final SocialLinkDto link = new SocialLinkDto(SocialPlatforms.of(url), url);
            if (!CUSTOM.equals(entry.menuEntry().type()) || !SocialLinks.isWebAddress(url)) {
                this.warnings.add(ImportWarning.MENU_ENTRY_NO_TARGET.with(Map.of(ImportWarning.ENTRY, this.label(entry, new Target(null, null, null)))));
            } else if (links.size() < SocialLinks.MAX_LINKS) {
                links.add(link);
            }
        }
        return links;
    }

    /** How many main entries the menu would have — built on the side, its notes not kept. */
    private long trial(final List<WxrExport.Item> entries) {
        final WxrMenus trial = new WxrMenus(this.pages, this.oldSitePage, this.language);
        return trial.items(entries, MenuItemDto.DEEPEST).stream().filter(item -> item.level() == 0).count();
    }

    /** The first MAX_MAIN_ENTRIES main entries with what is below them; the rest named in the report. */
    private List<MenuItemDto> limited(final List<MenuItemDto> items) {
        final List<MenuItemDto> kept = new ArrayList<>();
        int main = 0;
        boolean dropping = false;
        for (final MenuItemDto item : items) {
            if (item.level() == 0) {
                main++;
                dropping = main > MenuService.MAX_MAIN_ENTRIES;
            }
            if (dropping) {
                this.warnings.add(ImportWarning.MENU_ENTRY_TOO_MANY.with(Map.of(ImportWarning.ENTRY, item.labels().get(this.language),
                        ImportWarning.MAX, String.valueOf(MenuService.MAX_MAIN_ENTRIES))));
            } else {
                kept.add(item);
            }
        }
        return kept;
    }

    /** The entries in their order, each below the one above it (at most {@code deepest}). */
    private List<MenuItemDto> items(final List<WxrExport.Item> entries, final int deepest) {
        final Map<Long, List<WxrExport.Item>> children = new HashMap<>();
        final List<WxrExport.Item> top = new ArrayList<>();
        final Map<Long, WxrExport.Item> byId = new HashMap<>();
        entries.forEach(entry -> byId.put(entry.id(), entry));
        for (final WxrExport.Item entry : entries) {
            final long parent = entry.menuEntry().parent();
            if (parent != 0 && byId.containsKey(parent)) {
                children.computeIfAbsent(parent, _ -> new ArrayList<>()).add(entry);
            } else {
                top.add(entry);
            }
        }
        final List<MenuItemDto> items = new ArrayList<>();
        this.add(top, 0, deepest, children, items);
        return items;
    }

    private void add(final List<WxrExport.Item> entries, final int level, final int deepest, final Map<Long, List<WxrExport.Item>> children,
                     final List<MenuItemDto> items) {
        final List<WxrExport.Item> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingInt(entry -> entry.menuEntry().order()));
        for (final WxrExport.Item entry : sorted) {
            final List<WxrExport.Item> below = children.getOrDefault(entry.id(), List.of());
            Target target = this.target(entry);
            if (!target.exists() && this.isHeading(entry)) {
                target = this.firstBelow(below, children);
            }
            final String label = this.label(entry, target);
            if (!target.exists() || label.isBlank()) {
                ImportWarning why = ImportWarning.MENU_ENTRY_CATEGORY;
                if (POST_TYPE.equals(entry.menuEntry().type()) || CUSTOM.equals(entry.menuEntry().type())) {
                    why = ImportWarning.MENU_ENTRY_NO_TARGET;
                }
                this.warnings.add(why.with(Map.of(ImportWarning.ENTRY, label)));
                // what was below it moves up to its place
                this.add(below, level, deepest, children, items);
                continue;
            }
            items.add(new MenuItemDto(Map.of(this.language, label), target.pageId(), target.url(), Math.min(level, deepest), null, false));
            this.add(below, level + 1, deepest, children, items);
        }
    }

    /** The first entry below that leads somewhere — a "#" heading leads there. */
    private Target firstBelow(final List<WxrExport.Item> below, final Map<Long, List<WxrExport.Item>> children) {
        final List<WxrExport.Item> sorted = new ArrayList<>(below);
        sorted.sort(Comparator.comparingInt(entry -> entry.menuEntry().order()));
        for (final WxrExport.Item entry : sorted) {
            final Target target = this.target(entry);
            if (target.exists()) {
                return target;
            }
            final Target deeper = this.firstBelow(children.getOrDefault(entry.id(), List.of()), children);
            if (deeper.exists()) {
                return deeper;
            }
        }
        return new Target(null, null, null);
    }

    /** A custom entry without an address of its own ("#" or nothing): only a heading above its sub-entries. */
    private boolean isHeading(final WxrExport.Item entry) {
        final String url = entry.menuEntry().url();
        return CUSTOM.equals(entry.menuEntry().type()) && (url == null || url.isBlank() || url.startsWith("#"));
    }

    private Target target(final WxrExport.Item entry) {
        final WxrExport.MenuEntry menu = entry.menuEntry();
        if (POST_TYPE.equals(menu.type())) {
            final Page page = this.pages.get(menu.objectId());
            if (page == null) {
                return new Target(null, null, null);
            }
            return new Target(page.id(), null, page.title());
        }
        if (!CUSTOM.equals(menu.type()) || this.isHeading(entry)) {
            return new Target(null, null, null);
        }
        // a link to the old site leads to the page that came along — or nowhere: the old site goes away
        final Long old = this.oldSitePage.apply(menu.url());
        if (old != null) {
            // 0 is no WordPress id: nothing here
            final Page page = this.pages.get(old);
            if (page == null) {
                return new Target(null, null, null);
            }
            return new Target(page.id(), null, page.title());
        }
        if (Urls.isSafe(menu.url())) {
            return new Target(null, menu.url(), null);
        }
        return new Target(null, null, null);
    }

    /** The entry's own name in WordPress, else the title of what it leads to — as text: WordPress writes "&amp;" for "&". */
    private String label(final WxrExport.Item entry, final Target target) {
        final String own = entry.title() == null ? "" : Parser.unescapeEntities(entry.title(), false).strip();
        String label = own;
        if (label.isEmpty() && target.title() != null) {
            label = target.title().strip();
        }
        if (label.length() > MenuItemDto.MAX_LABEL) {
            return label.substring(0, MenuItemDto.MAX_LABEL);
        }
        return label;
    }
}
