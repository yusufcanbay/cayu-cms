package de.cayu.cms.core.wordpress.control;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;

/**
 * Reads a WordPress export (WXR, an RSS file with WordPress elements) as a stream — no DTD, no external entities,
 * so a prepared file cannot read files of the server or call other servers (XXE). Only the elements CaYu needs.
 */
public final class WxrParser {

    private static final String THUMBNAIL = "_thumbnail_id";
    private static final String ALT = "_wp_attachment_image_alt";
    /** Elements of an item in the WordPress export (WXR) that are kept, by their name. */
    private static final String TITLE = "title";
    private static final String POST_ID = "post_id";
    private static final String POST_TYPE = "post_type";
    private static final String STATUS = "status";
    private static final String POST_NAME = "post_name";
    private static final String POST_DATE = "post_date";
    private static final String ATTACHMENT_URL = "attachment_url";
    /** The address of the page or post on the old site — links in the content point there. */
    private static final String LINK = "link";
    /** Position of a menu entry, and the menu it is in ({@code <category domain="nav_menu">}). */
    private static final String MENU_ORDER = "menu_order";
    private static final String CATEGORY = "category";
    private static final String NAV_MENU = "nav_menu";
    /** content:encoded holds the post, excerpt:encoded its excerpt (told apart by the namespace). */
    private static final String CONTENT = "content";
    private static final String EXCERPT = "excerpt";

    /** The day at the start of a date and time: "2024-03-01" (characters). */
    private static final int DAY_LENGTH = 10;

    private WxrParser() {
    }

    public static WxrExport parse(final InputStream in) {
        final XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            final XMLStreamReader reader = factory.createXMLStreamReader(in);
            String baseSiteUrl = null;
            String baseBlogUrl = null;
            String title = null;
            final List<WxrExport.Item> items = new ArrayList<>();
            boolean wordPress = false;
            while (reader.hasNext()) {
                if (reader.next() != XMLStreamConstants.START_ELEMENT) {
                    continue;
                }
                final String namespace = reader.getNamespaceURI();
                // older WordPress writes "http://wordpress.org/export/1.2/", newer "https://…" — both are WordPress
                if (namespace != null && (namespace.startsWith("http://wordpress.org/export/") || namespace.startsWith("https://wordpress.org/export/"))) {
                    wordPress = true;
                }
                if ("base_site_url".equals(reader.getLocalName())) {
                    baseSiteUrl = reader.getElementText().strip();
                } else if (TITLE.equals(reader.getLocalName()) && title == null) {
                    // the first title is the one of the website (those of the items are read with them)
                    title = reader.getElementText().strip();
                } else if ("base_blog_url".equals(reader.getLocalName())) {
                    baseBlogUrl = reader.getElementText().strip();
                } else if ("item".equals(reader.getLocalName())) {
                    items.add(item(reader));
                }
            }
            if (!wordPress) {
                throw ApiErrors.badRequest("import.notWordPress");
            }
            // the website itself: on WordPress.com (and in a multisite) base_site_url is the network ("https://wordpress.com/"), base_blog_url the site
            final String siteUrl;
            if (baseBlogUrl != null && !baseBlogUrl.isEmpty()) {
                siteUrl = baseBlogUrl;
            } else {
                siteUrl = baseSiteUrl;
            }
            return new WxrExport(siteUrl, title, items);
        } catch (final XMLStreamException _) {
            throw ApiErrors.badRequest("import.unreadable");
        }
    }

    /** One {@code <item>}; the reader stands on its start and is left after its end. */
    private static WxrExport.Item item(final XMLStreamReader reader) throws XMLStreamException {
        final Map<String, String> values = new HashMap<>();
        final Map<String, String> meta = new HashMap<>();
        String metaKey = null;
        int depth = 1;
        while (depth > 0) {
            final int event = reader.next();
            if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
                continue;
            }
            if (event != XMLStreamConstants.START_ELEMENT) {
                continue;
            }
            final String name = reader.getLocalName();
            final String namespace = reader.getNamespaceURI() == null ? "" : reader.getNamespaceURI();
            switch (name) {
                case "postmeta" -> {
                    depth++;
                    metaKey = null;
                }
                case "meta_key" -> metaKey = reader.getElementText().strip();
                case "meta_value" -> {
                    final String value = reader.getElementText();
                    if (metaKey != null) {
                        meta.put(metaKey, value.strip());
                    }
                }
                // content:encoded and excerpt:encoded share the name
                case "encoded" -> values.put(namespace.contains(EXCERPT) ? EXCERPT : CONTENT, reader.getElementText());
                case CATEGORY -> {
                    final boolean menu = NAV_MENU.equals(reader.getAttributeValue(null, "domain"));
                    final String text = reader.getElementText().strip();
                    if (menu) {
                        values.put(NAV_MENU, text);
                    }
                }
                case TITLE, POST_ID, POST_TYPE, STATUS, POST_NAME, POST_DATE, ATTACHMENT_URL, LINK, MENU_ORDER ->
                        values.put(name, reader.getElementText());
                default -> skip(reader);
            }
        }
        return new WxrExport.Item(number(values.get(POST_ID)), values.getOrDefault(POST_TYPE, ""),
                values.getOrDefault(STATUS, ""), values.getOrDefault(TITLE, "").strip(),
                values.getOrDefault(POST_NAME, "").strip(), values.getOrDefault(CONTENT, ""),
                date(values.get(POST_DATE)), blankToNull(values.get(ATTACHMENT_URL)), blankToNull(meta.get(ALT)),
                meta.containsKey(THUMBNAIL) ? number(meta.get(THUMBNAIL)) : null, blankToNull(values.get(LINK)), menuEntry(values, meta));
    }

    /** What makes an item a menu entry; null for everything else. */
    private static WxrExport.MenuEntry menuEntry(final Map<String, String> values, final Map<String, String> meta) {
        if (!values.containsKey(NAV_MENU)) {
            return null;
        }
        // a missing or broken number: 0 (no entry above it, no target)
        return new WxrExport.MenuEntry(values.get(NAV_MENU), (int) number(values.get(MENU_ORDER)), number(meta.get("_menu_item_menu_item_parent")),
                meta.getOrDefault("_menu_item_type", ""), meta.getOrDefault("_menu_item_object", ""), number(meta.get("_menu_item_object_id")),
                blankToNull(meta.get("_menu_item_url")));
    }

    /** Skips an element the parser does not need, with everything inside it. */
    private static void skip(final XMLStreamReader reader) throws XMLStreamException {
        int depth = 1;
        while (depth > 0) {
            final int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            }
        }
    }

    private static long number(final String text) {
        try {
            return text == null ? 0 : Long.parseLong(text.strip());
        } catch (final NumberFormatException _) {
            // a broken number in the export: no id, the item is matched by nothing
            return 0;
        }
    }

    /** {@code 2024-03-01 09:30:00} → the day; "0000-00-00 …" (never published) → null. */
    private static LocalDate date(final String text) {
        final String written = text == null ? "" : text.strip();
        if (written.length() < DAY_LENGTH) {
            return null;
        }
        try {
            return LocalDate.parse(written.substring(0, DAY_LENGTH));
        } catch (final DateTimeParseException _) {
            // a broken date in the export: the post gets no date, like one never published
            return null;
        }
    }

    private static String blankToNull(final String text) {
        return TextRules.strippedOrNull(text);
    }
}
