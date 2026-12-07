package de.cayu.cms.core.publish.control;

import java.util.ArrayList;
import java.util.List;

import de.cayu.cms.core.publish.control.SiteModel.MenuLink;

/** The way to the current page through the main menu: breadcrumbs and the entry whose pages are the tabs below the header. */
final class MenuWay {

    private MenuWay() {
    }

    /**
     * The way to the current page through the main menu: "Rathaus › Bürgerservice › Ausweis" — only where the tabs show
     * the pages of an entry below a main entry (see section): then the tabs of the main entry are gone and the way leads
     * back up. On a main entry's page and its direct sub pages the menu and the tabs say it all — empty there.
     */
    static List<MenuLink> breadcrumbs(final List<MenuLink> menu, final String path) {
        final List<MenuLink> way = new ArrayList<>();
        if (!wayTo(menu, path, way)) {
            return List.of();
        }
        final MenuLink section = deepestWithChildren(way);
        if (section != null && section != way.getFirst()) {
            return way;
        }
        return List.of();
    }

    /**
     * The entry whose pages are the tabs below the header: the deepest one on the way to the current page that has entries
     * below it — on "Rathaus" its pages, on "Bürgerservice" (or one of its pages) those of "Bürgerservice". One row of
     * tabs only; the way back up is the breadcrumbs. Null outside a section.
     */
    static MenuLink section(final List<MenuLink> menu, final String path) {
        final List<MenuLink> way = new ArrayList<>();
        if (!wayTo(menu, path, way)) {
            return null;
        }
        return deepestWithChildren(way);
    }

    private static MenuLink deepestWithChildren(final List<MenuLink> way) {
        return way.reversed().stream().filter(link -> !link.children().isEmpty()).findFirst().orElse(null);
    }

    private static boolean wayTo(final List<MenuLink> links, final String path, final List<MenuLink> way) {
        for (final MenuLink link : links) {
            way.add(link);
            if (link.href().equals(path) || wayTo(link.children(), path, way)) {
                return true;
            }
            way.removeLast();
        }
        return false;
    }
}
