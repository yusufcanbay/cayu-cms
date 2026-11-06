package de.cayu.cms.core.navigation.control;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.cayu.cms.core.navigation.boundary.MenuItemDto;

/**
 * A menu is a list in order with the tree in the levels (MenuItemDto): an entry hangs below the last entry of the level above it. Going through the
 * list, this keeps that last entry per level — where a menu is saved and where the preview of a website template draws one.
 */
public final class MenuLevels<T> {

    private final List<T> last = new ArrayList<>(Collections.nCopies(MenuItemDto.DEEPEST + 1, null));

    /**
     * The next entry of the list, on its level: the entry it hangs below, null on the first level. Without an entry above it (the list starts
     * deeper) it stands on the first level — saving refuses that before, the preview of a template takes it as it is.
     */
    public T add(final T entry, final int level) {
        final T parent = level == 0 ? null : this.last.get(level - 1);
        final int placed = parent == null ? 0 : level;
        this.last.set(placed, entry);
        // a new entry ends the branches below the one before it
        for (int deeper = placed + 1; deeper < this.last.size(); deeper++) {
            this.last.set(deeper, null);
        }
        return parent;
    }
}
