package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The icons a component may show (e.g. on a card): a chosen set of Tabler Icons (MIT), written by
 * {@code design-system/scripts/generate-site-icons.mjs}. They go inline into the page — nothing is loaded from
 * elsewhere — and are decoration: the text next to them says what they mean.
 */
public final class SiteIcons {

    private static final Map<String, String> ICONS = load();

    private SiteIcons() {
    }

    public static boolean exists(final String name) {
        return name != null && ICONS.containsKey(name);
    }

    /** Name → inner SVG (the drawing elements), for the admin's icon choice. */
    public static Map<String, String> all() {
        return ICONS;
    }

    /** The whole SVG in the text colour, hidden from screen readers; empty for an unknown icon. */
    public static String svg(final String name) {
        final String inner = ICONS.get(name);
        return inner == null ? "" : "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" fill=\"none\""
                + " stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\""
                + " aria-hidden=\"true\" focusable=\"false\">" + inner + "</svg>";
    }

    private static Map<String, String> load() {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream("site-icons/site-icons.json")) {
            if (in == null) {
                return Map.of();
            }
            final JsonNode json = new ObjectMapper().readTree(in);
            final Map<String, String> icons = new LinkedHashMap<>();
            json.properties().forEach(entry -> icons.put(entry.getKey(), entry.getValue().asText()));
            return Collections.unmodifiableMap(icons);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
