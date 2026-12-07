package de.cayu.cms.core.area.control;

import java.util.Set;
import java.util.UUID;

/**
 * What a signed-in person may change: the whole website (admins, the editorial team without areas, the admin token) or only the pages of
 * their areas — {@code areaPages} the pages at the top of each area, {@code pages} those and everything below them in the main menu.
 */
public record Area(boolean whole, Set<UUID> areaPages, Set<UUID> pages) {

    public static final Area WHOLE = new Area(true, Set.of(), Set.of());

    public boolean contains(final UUID page) {
        return this.whole || this.pages.contains(page);
    }
}
