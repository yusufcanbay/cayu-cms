package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * An own colour of the website: the admin computes both Material 3 palettes from it (design-system/js/sitePalette.js,
 * the same code as for the preset colours) and sends them along. Here they are checked like the preset palettes at
 * build time — every role a colour, every pair the themes use with enough contrast (WCAG AA, roles and pairs from
 * {@code css/colors/check.json}). So whatever is sent, the website stays readable. The high contrast variants
 * ({@code calmHigh}, {@code vividHigh}, for visitors who ask for it in their system) need 7:1 for every pair; own colours
 * saved before they existed have none and simply keep the standard contrast. Each may come with the surfaces of the
 * backgrounds "white" and "colored" ({@code "calm-white"}, …), checked together with their palette.
 */
public final class CustomPalette {

    public static final String KEY = "custom";
    public static final List<String> VARIANTS = List.of("calm", "vivid", "brand");
    /** Own colours saved before "brand" existed have only these two — still fine, "brand" then shows "calm". */
    private static final List<String> REQUIRED = List.of("calm", "vivid");
    private static final String HIGH = "High";
    /** The colours of the page itself, in CSS. */
    private static final String ROOT = ":root";
    /** A colour that is no {@code #rrggbb}, or palettes not made from it. */
    private static final String INVALID_COLOR = "design.invalidColor";
    /** A colour as #rrggbb (see TextRules.HEX_COLOR). */
    private static final Pattern HEX = Pattern.compile(TextRules.HEX_COLOR);
    private static final Check CHECK = load();

    private record Pair(String foreground, String background, double minimum) {
    }

    private record Check(List<String> roles, List<Pair> pairs, double highMinimum, List<String> surfaceRoles,
                         List<String> backgrounds) {
    }

    private CustomPalette() {
    }

    public static boolean isColor(final String value) {
        return value != null && HEX.matcher(value).matches();
    }

    /** Both variants, checked and normalised (lower-case, only the known roles) — or a bad request. */
    public static ObjectNode validate(final JsonNode palettes) {
        if (palettes == null || !palettes.isObject()) {
            throw ApiErrors.badRequest(INVALID_COLOR);
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        for (final String variant : VARIANTS) {
            final JsonNode colors = palettes.get(variant);
            if (!REQUIRED.contains(variant) && (colors == null || colors.isNull())) {
                continue;
            }
            final ObjectNode checked = checked(colors, false);
            result.set(variant, checked);
            withBackgrounds(palettes, variant, checked, false, result);
            final JsonNode high = palettes.get(variant + HIGH);
            if (high != null && !high.isNull()) {
                final ObjectNode checkedHigh = checked(high, true);
                result.set(variant + HIGH, checkedHigh);
                withBackgrounds(palettes, variant + HIGH, checkedHigh, true, result);
            }
        }
        return result;
    }

    /**
     * The surfaces of the other backgrounds ({@code "calm-white": {surface roles}}), each checked together with the
     * palette it belongs to; missing ones (colours saved before) simply keep the tinted surfaces.
     */
    private static void withBackgrounds(final JsonNode palettes, final String key, final ObjectNode palette, final boolean high,
                                        final ObjectNode result) {
        for (final String background : CHECK.backgrounds()) {
            final JsonNode surfaces = palettes.get(key + "-" + background);
            if (surfaces == null || surfaces.isNull()) {
                continue;
            }
            final ObjectNode normalized = JsonNodeFactory.instance.objectNode();
            final ObjectNode merged = palette.deepCopy();
            for (final String role : CHECK.surfaceRoles()) {
                final String value = surfaces.path(role).asText(null);
                if (!isColor(value)) {
                    throw ApiErrors.badRequest(INVALID_COLOR);
                }
                normalized.put(role, value.toLowerCase());
                merged.put(role, value.toLowerCase());
            }
            checkPairs(merged, high);
            result.set(key + "-" + background, normalized);
        }
    }

    /** One palette: every role a colour, every pair with enough contrast (high contrast: CHECK.highMinimum()). */
    private static ObjectNode checked(final JsonNode colors, final boolean high) {
        final ObjectNode normalized = JsonNodeFactory.instance.objectNode();
        for (final String role : CHECK.roles()) {
            final String value = colors == null ? null : colors.path(role).asText(null);
            if (!isColor(value)) {
                throw ApiErrors.badRequest(INVALID_COLOR);
            }
            normalized.put(role, value.toLowerCase());
        }
        checkPairs(normalized, high);
        return normalized;
    }

    private static void checkPairs(final ObjectNode colors, final boolean high) {
        for (final Pair pair : CHECK.pairs()) {
            final double minimum = high ? CHECK.highMinimum() : pair.minimum();
            if (contrast(colors.get(pair.foreground()).asText(), colors.get(pair.background()).asText()) < minimum) {
                throw ApiErrors.badRequest("design.lowContrast");
            }
        }
    }

    /** Whether stored palettes are still fine (else the design falls back to a preset colour). */
    public static boolean isValid(final JsonNode palettes) {
        try {
            validate(palettes);
            return true;
        } catch (final RuntimeException _) {
            // what validate refuses (with its reason for the admin when saving) — here only: not usable, the design takes a preset colour
            return false;
        }
    }

    /**
     * {@code :root { --md-sys-color-…: #…; }} of one variant, plus its high contrast palette for
     * {@code prefers-contrast: more} when there is one — only checked hex values end up here.
     */
    public static String css(final JsonNode palettes, final String variant) {
        final ObjectNode checked = validate(palettes);
        final String key = checked.has(variant) ? variant : VARIANTS.getFirst();
        final StringBuilder css = new StringBuilder("/* Own colour of the website, Material 3, WCAG AA checked. */\n");
        appendBlock(css, ROOT, checked.get(key), CHECK.roles(), "");
        appendBackgrounds(css, checked, key, "");
        final JsonNode high = checked.get(key + HIGH);
        if (high != null) {
            css.append("\n@media (prefers-contrast: more) {\n");
            appendBlock(css, ROOT, high, CHECK.roles(), "    ");
            appendBackgrounds(css, checked, key + HIGH, "    ");
            css.append("}\n");
        }
        return css.toString();
    }

    /** The surfaces of the other backgrounds as classes of {@code <body>}, like the preset palettes. */
    private static void appendBackgrounds(final StringBuilder css, final ObjectNode checked, final String key, final String indent) {
        for (final String background : CHECK.backgrounds()) {
            final JsonNode surfaces = checked.get(key + "-" + background);
            if (surfaces != null) {
                appendBlock(css, ".cayu-surface-" + background, surfaces, CHECK.surfaceRoles(), indent);
            }
        }
    }

    private static void appendBlock(final StringBuilder css, final String selector, final JsonNode colors, final List<String> roles,
                                    final String indent) {
        css.append(indent).append(selector).append(" {\n");
        for (final String role : roles) {
            // "onPrimaryContainer" → "on-primary-container": "-" before each capital
            css.append(indent).append("    --md-sys-color-").append(role.replaceAll("([A-Z])", "-$1").toLowerCase()).append(": ")
                    .append(colors.get(role).asText()).append(";\n");
        }
        css.append(indent).append("}\n");
    }

    static double contrast(final String foreground, final String background) {
        final double first = luminance(foreground);
        final double second = luminance(background);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    private static double luminance(final String hex) {
        final double[] channels = new double[3];
        for (int index = 0; index < 3; index++) {
            final double value = Integer.parseInt(hex.substring(1 + 2 * index, 3 + 2 * index), 16) / 255.0;
            channels[index] = value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    private static Check load() {
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("site-assets/design-system/css/colors/check.json")) {
            if (in == null) {
                throw new IllegalStateException("check.json is missing — run the palette script");
            }
            final JsonNode json = new ObjectMapper().readTree(in);
            final List<String> roles = new ArrayList<>();
            json.get("roles").forEach(role -> roles.add(role.asText()));
            final List<Pair> pairs = new ArrayList<>();
            json.get("pairs").forEach(pair -> pairs.add(new Pair(pair.get(0).asText(), pair.get(1).asText(), pair.get(2).asDouble())));
            final List<String> surfaceRoles = new ArrayList<>();
            json.get("surfaceRoles").forEach(role -> surfaceRoles.add(role.asText()));
            final List<String> backgrounds = new ArrayList<>();
            json.get("backgrounds").forEach(background -> backgrounds.add(background.asText()));
            return new Check(List.copyOf(roles), List.copyOf(pairs), json.get("highMinimum").asDouble(), List.copyOf(surfaceRoles),
                    List.copyOf(backgrounds));
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
