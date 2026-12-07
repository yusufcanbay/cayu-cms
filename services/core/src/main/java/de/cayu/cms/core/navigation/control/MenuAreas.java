package de.cayu.cms.core.navigation.control;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import de.cayu.cms.core.navigation.boundary.MenuItemDto;

/**
 * Areas in the main menu (ticket #34): the flat list in order, the tree in the levels (MenuItemDto) — an entry's sub entries are the ones
 * right after it with a deeper level.
 */
final class MenuAreas {

    /** Not inside an area right now. */
    private static final int OUTSIDE = -1;

    private MenuAreas() {
    }

    /** These pages and the pages of every entry below one of their entries, all levels down. */
    static Set<UUID> pagesBelow(final List<MenuItemDto> items, final Set<UUID> areaPages) {
        final Set<UUID> pages = new HashSet<>(areaPages);
        int areaLevel = OUTSIDE;
        for (final MenuItemDto item : items) {
            if (areaLevel != OUTSIDE && item.level() > areaLevel) {
                if (item.pageId() != null) {
                    pages.add(item.pageId());
                }
                continue;
            }
            areaLevel = OUTSIDE;
            if (item.pageId() != null && areaPages.contains(item.pageId())) {
                areaLevel = item.level();
            }
        }
        return pages;
    }

    /**
     * Puts {@code entry} as the last sub entry of the first entry of {@code parentPage} (its level is set here); returns where, or -1 if that
     * page has no entry or its entry is on the deepest level already.
     */
    static int insertBelow(final List<MenuItemDto> items, final UUID parentPage, final MenuItemDto entry) {
        int parent = OUTSIDE;
        for (int index = 0; index < items.size(); index++) {
            if (parentPage.equals(items.get(index).pageId())) {
                parent = index;
                break;
            }
        }
        if (parent == OUTSIDE || items.get(parent).level() >= MenuItemDto.DEEPEST) {
            return OUTSIDE;
        }
        final int level = items.get(parent).level();
        int at = parent + 1;
        while (at < items.size() && items.get(at).level() > level) {
            at++;
        }
        items.add(at, new MenuItemDto(entry.labels(), entry.pageId(), entry.url(), level + 1, entry.icon(), entry.button()));
        return at;
    }
}
