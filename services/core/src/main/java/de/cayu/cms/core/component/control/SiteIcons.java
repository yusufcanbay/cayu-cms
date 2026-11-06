package de.cayu.cms.core.component.control;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import de.cayu.cms.core.common.Resources;

/**
 * The icons a component may show (e.g. on a card): a chosen set of Tabler Icons (MIT), written by
 * {@code design-system/scripts/generate-site-icons.mjs}. They go inline into the page — nothing is loaded from
 * elsewhere — and are decoration: the text next to them says what they mean.
 */
public final class SiteIcons {

    private static final IconSet SET = Resources.readGenerated("site-icons/site-icons.json", IconSet.class);
    private static final Map<String, String> ICONS = Collections.unmodifiableMap(SET.icons());

    /**
     * site-icons.json as the icon script writes it: the attributes of the {@code <svg>} around each icon (their drawing style, the same in the
     * admin), the groups (general, health, …; each a list of names) and name → inner SVG.
     */
    public record IconSet(String frame, Map<String, List<String>> groups, Map<String, String> icons) {
    }

    private SiteIcons() {
    }

    public static boolean exists(final String name) {
        return name != null && ICONS.containsKey(name);
    }

    /** All of them, for the admin's icon choice. */
    public static IconSet all() {
        return SET;
    }

    /** The whole SVG in the text colour, hidden from screen readers; empty for an unknown icon. */
    public static String svg(final String name) {
        final String inner = ICONS.get(name);
        if (inner == null) {
            return "";
        }
        return "<svg " + SET.frame() + " aria-hidden=\"true\" focusable=\"false\">" + inner + "</svg>";
    }
}
