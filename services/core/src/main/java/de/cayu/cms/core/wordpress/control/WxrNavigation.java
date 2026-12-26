package de.cayu.cms.core.wordpress.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The menus of block themes (WordPress 6 and later, e.g. Twenty Twenty-Five): not menu entries of their own, but a post of the kind "wp_navigation"
 * whose content is blocks — {@code navigation-link} (a page, post or address), {@code navigation-submenu} (a heading with entries below it) and
 * {@code page-list} (all pages). Turned into the menu entries of classic themes, so both kinds go through {@link WxrMenus} alike. Only published ones
 * — drafts were never shown.
 */
final class WxrNavigation {

    /**
     * A navigation block, as WordPress writes it into the content: "<!-- ", an optional "/" (group 1: the end of a submenu), "wp:", its name
     * (group 2: navigation-link, navigation-submenu or page-list), optionally a space and its settings as JSON (group 3), up to "-->".
     * "<!-- wp:navigation-link {"label":"Team","id":12} /-->" ✓, "<!-- /wp:navigation-submenu -->" ✓, "<!-- wp:paragraph -->" ✗.
     * The settings at most 2000 characters (no ">" in them, WordPress escapes it): a prepared file cannot keep the search busy.
     */
    private static final Pattern BLOCK = Pattern.compile("<!--\\s*(/?)wp:(navigation-link|navigation-submenu|page-list)(?:\\s+(\\{[^>]{0,2000}?}))?\\s*/?-->",
            Pattern.DOTALL);
    private static final String NAVIGATION = "wp_navigation";
    private static final String PUBLISHED = "publish";
    private static final String CUSTOM = "custom";
    private static final String POST_TYPE = "post_type";
    /** A category: so called by a block ("kind") and by a classic menu entry ("type") alike. */
    private static final String TAXONOMY = "taxonomy";
    private static final String LABEL = "label";
    private static final ObjectMapper JSON = JsonMapper.builder().build();

    /** Ids for the entries made here — below 0, so they never meet those of WordPress. */
    private long next = -1;
    private int order;

    private WxrNavigation() {
    }

    /** The entries of every published block menu of the export (each its own menu, named by its title). */
    static List<WxrExport.Item> entries(final List<WxrExport.Item> items) {
        final WxrNavigation navigation = new WxrNavigation();
        final List<WxrExport.Item> pages = items.stream().filter(WxrExport.Item::isPage).toList();
        final List<WxrExport.Item> entries = new ArrayList<>();
        final Set<String> names = new HashSet<>();
        for (final WxrExport.Item item : items) {
            if (NAVIGATION.equals(item.type()) && PUBLISHED.equals(item.status())) {
                final String title = item.title().isBlank() ? NAVIGATION : item.title();
                String name = title;
                // block themes often have several called "Navigation": each stays a menu of its own
                for (int number = 2; !names.add(name); number++) {
                    name = title + " (" + number + ")";
                }
                entries.addAll(navigation.of(name, item.content(), pages));
            }
        }
        return entries;
    }

    private List<WxrExport.Item> of(final String menu, final String content, final List<WxrExport.Item> pages) {
        // the parts of a BLOCK
        // "/" at the end of a submenu, else empty
        final int closing = 1;
        // its name: navigation-link
        final int name = 2;
        // its settings: {"label": …}
        final int settings = 3;
        final List<WxrExport.Item> entries = new ArrayList<>();
        final Deque<Long> parents = new ArrayDeque<>();
        final Matcher block = BLOCK.matcher(content == null ? "" : content);
        while (block.find()) {
            final long parent = parents.isEmpty() ? 0 : parents.peek();
            if (!block.group(closing).isEmpty()) {
                if (!parents.isEmpty()) {
                    parents.pop();
                }
                continue;
            }
            final JsonNode attributes = attributes(block.group(settings));
            switch (block.group(name)) {
                case "page-list" -> pages.forEach(page -> entries.add(this.entry(menu, parent, POST_TYPE, page.id(), null, "")));
                case "navigation-submenu" -> {
                    final WxrExport.Item submenu = this.link(menu, parent, attributes);
                    entries.add(submenu);
                    parents.push(submenu.id());
                }
                default -> entries.add(this.link(menu, parent, attributes));
            }
        }
        return entries;
    }

    /** A link: to a page or post by its id ("kind": "post-type"), to a category ("taxonomy"), else to its address. */
    private WxrExport.Item link(final String menu, final long parent, final JsonNode attributes) {
        final String label = attributes.path(LABEL).asString("");
        final String kind = attributes.path("kind").asString(CUSTOM);
        final long id = attributes.path("id").asLong(0);
        if ("post-type".equals(kind) && id != 0) {
            return this.entry(menu, parent, POST_TYPE, id, null, label);
        }
        if (TAXONOMY.equals(kind)) {
            return this.entry(menu, parent, TAXONOMY, id, null, label);
        }
        return this.entry(menu, parent, CUSTOM, 0, attributes.path("url").asString(""), label);
    }

    private WxrExport.Item entry(final String menu, final long parent, final String type, final long objectId, final String url, final String label) {
        final long id = this.next--;
        return new WxrExport.Item(id, "nav_menu_item", PUBLISHED, label, "", "", null, null, null, null, null,
                new WxrExport.MenuEntry(menu, ++this.order, parent, type, "", objectId, url));
    }

    /** The settings of a block; broken or none: empty (the entry then has no target and goes, named in the report). */
    private static JsonNode attributes(final String json) {
        if (json == null) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            return JSON.readTree(json);
        } catch (final JacksonException exception) {
            // not JSON: the block is taken as one without settings
            return JsonNodeFactory.instance.objectNode();
        }
    }
}
