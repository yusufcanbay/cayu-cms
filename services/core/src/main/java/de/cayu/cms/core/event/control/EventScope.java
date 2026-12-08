package de.cayu.cms.core.event.control;

import java.util.Set;
import java.util.UUID;

/**
 * Which dates a person may change: {@code all} — every date and the categories themselves; otherwise only dates with one of {@code categories}
 * (none: no date at all — someone with areas, ticket #34, but no category).
 */
public record EventScope(boolean all, Set<UUID> categories) {

    public static final EventScope ALL = new EventScope(true, Set.of());

    /** A date with these categories is the person's. */
    public boolean covers(final Set<UUID> eventCategories) {
        return this.all || eventCategories.stream().anyMatch(this.categories::contains);
    }
}
