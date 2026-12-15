package de.cayu.cms.core.footer.control;

import tools.jackson.databind.JsonNode;

import de.cayu.cms.core.common.ApiErrors;

/**
 * How many columns the footer has side by side on wide screens (ticket #45): as many as fit ({@link #AUTO}, stored by leaving it out) or a number from 1
 * to {@link #MAX}. On phones the blocks always stand one below the other, on tablets at most two side by side (theme.css).
 */
public final class FooterColumns {

    /** As many columns as fit — the footer of every website before the number could be chosen. */
    public static final String AUTO = "auto";
    /** Most columns: more get too narrow for an address or opening hours even on a wide screen. */
    public static final int MAX = 4;
    /** The number of a footer that has none chosen. */
    public static final int NONE = 0;

    private FooterColumns() {
    }

    /** The number chosen in a stored footer, {@link #NONE} for as many as fit. */
    public static int of(final JsonNode footer) {
        final JsonNode columns = footer.path(FooterJson.COLUMNS);
        if (columns.isInt() && columns.asInt() >= 1 && columns.asInt() <= MAX) {
            return columns.asInt();
        }
        return NONE;
    }

    /** The number as given — missing or {@link #AUTO} is as many as fit ({@link #NONE}); refused unless 1 to {@link #MAX}. */
    public static int checked(final JsonNode columns, final String invalid) {
        if (columns.isMissingNode() || columns.isNull() || AUTO.equals(columns.asString(null))) {
            return NONE;
        }
        if (!columns.isInt() || columns.asInt() < 1 || columns.asInt() > MAX) {
            throw ApiErrors.badRequest(invalid);
        }
        return columns.asInt();
    }
}
