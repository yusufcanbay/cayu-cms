package de.cayu.cms.core.wordpress.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The colour of the old website, if the export has it: block themes keep the colours people chose in the site editor as "wp_global_styles" (JSON).
 * The colour of links if it is one, else the most colourful of the palette — not white, black or grey. Only a suggestion: the admin offers it as the
 * own colour of the design, where its shades are computed and their contrast checked. Classic themes keep their colours in the customizer, which
 * WordPress does not export — then there is none.
 */
final class WxrColors {

    /** A colour as WordPress writes it: "#", then 6 or 3 hex digits. "#F5B684" ✓, "#fff" ✓, "rgb(0,0,0)" ✗, "var(--x)" ✗. */
    private static final Pattern HEX = Pattern.compile("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{3})$");
    /**
     * A colour of the palette named in a style: "var(--wp--preset--color--", its slug (group 1: small letters, digits, "-"), ")".
     * "var(--wp--preset--color--accent-1)" ✓, "var(--x)" ✗.
     */
    private static final Pattern PRESET = Pattern.compile("^var\\(--wp--preset--color--([a-z0-9-]+)\\)$");
    /** Below this a colour is grey — no colour of its own to build a design on. */
    private static final double MIN_SATURATION = 0.25;
    private static final double MIN_LIGHTNESS = 0.15;
    private static final double MAX_LIGHTNESS = 0.85;
    private static final String COLOR = "color";
    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private WxrColors() {
    }

    /** The colour of the old website as "#rrggbb", or null. */
    static String of(final List<WxrExport.Item> items) {
        for (final WxrExport.Item item : items) {
            if ("wp_global_styles".equals(item.type()) && "publish".equals(item.status())) {
                final String color = colorOf(item.content());
                if (color != null) {
                    return color;
                }
            }
        }
        return null;
    }

    private static String colorOf(final String content) {
        final JsonNode styles;
        try {
            styles = JSON.readTree(content == null ? "" : content);
        } catch (final JacksonException exception) {
            // not JSON: no colours to take
            return null;
        }
        if (styles == null) {
            return null;
        }
        final Map<String, String> palette = new HashMap<>();
        final List<String> colors = new ArrayList<>();
        for (final String origin : List.of("custom", "theme")) {
            for (final JsonNode entry : styles.path("settings").path(COLOR).path("palette").path(origin)) {
                final String hex = hex(entry.path(COLOR).asString(""));
                if (hex != null) {
                    palette.putIfAbsent(entry.path("slug").asString(""), hex);
                    colors.add(hex);
                }
            }
        }
        // the colour of links is the one the website stands out with
        final String link = resolved(styles.path("styles").path("elements").path("link").path(COLOR).path("text").asString(""), palette);
        if (link != null && isColourful(link)) {
            return link;
        }
        String best = null;
        double most = MIN_SATURATION;
        for (final String color : colors) {
            final double saturation = saturation(color);
            if (isColourful(color) && saturation >= most) {
                best = color;
                most = saturation;
            }
        }
        return best;
    }

    /** A colour itself or one of the palette by its slug. */
    private static String resolved(final String value, final Map<String, String> palette) {
        final String hex = hex(value);
        if (hex != null) {
            return hex;
        }
        final Matcher preset = PRESET.matcher(value);
        // the slug of a PRESET
        final int slug = 1;
        if (preset.matches()) {
            return palette.get(preset.group(slug));
        }
        return null;
    }

    /** "#F5B684" → "#f5b684", "#fff" → "#ffffff"; anything else: null. */
    static String hex(final String value) {
        if (!HEX.matcher(value.strip()).matches()) {
            return null;
        }
        final String digits = value.strip().substring(1).toLowerCase(Locale.ROOT);
        if (digits.length() == 3) {
            return "#" + digits.charAt(0) + digits.charAt(0) + digits.charAt(1) + digits.charAt(1) + digits.charAt(2) + digits.charAt(2);
        }
        return "#" + digits;
    }

    private static boolean isColourful(final String hex) {
        final double lightness = lightness(hex);
        return saturation(hex) >= MIN_SATURATION && lightness >= MIN_LIGHTNESS && lightness <= MAX_LIGHTNESS;
    }

    /** Saturation in HSL, 0 (grey) to 1. */
    private static double saturation(final String hex) {
        final double[] rgb = rgb(hex);
        final double max = Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
        final double min = Math.min(rgb[0], Math.min(rgb[1], rgb[2]));
        if (max == min) {
            return 0;
        }
        final double lightness = (max + min) / 2;
        return (max - min) / (1 - Math.abs(2 * lightness - 1));
    }

    private static double lightness(final String hex) {
        final double[] rgb = rgb(hex);
        return (Math.max(rgb[0], Math.max(rgb[1], rgb[2])) + Math.min(rgb[0], Math.min(rgb[1], rgb[2]))) / 2;
    }

    private static double[] rgb(final String hex) {
        final int value = Integer.parseInt(hex.substring(1), 16);
        return new double[] {((value >> 16) & 0xff) / 255.0, ((value >> 8) & 0xff) / 255.0, (value & 0xff) / 255.0};
    }
}
