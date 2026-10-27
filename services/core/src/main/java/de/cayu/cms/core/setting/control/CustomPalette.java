package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;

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
 * saved before they existed have none and simply keep the standard contrast.
 */
public final class CustomPalette {

    public static final String KEY = "custom";
    public static final List<String> VARIANTS = List.of("calm", "vivid", "brand");
    /** Own colours saved before "brand" existed have only these two — still fine, "brand" then shows "calm". */
    private static final List<String> REQUIRED = List.of("calm", "vivid");
    private static final String HIGH = "High";
    private static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Check CHECK = load();

    private record Pair(String foreground, String background, double minimum) {
    }

    private record Check(List<String> roles, List<Pair> pairs, double highMinimum) {
    }

    private CustomPalette() {
    }

    public static boolean isColor(final String value) {
        return value != null && HEX.matcher(value).matches();
    }

    /** Both variants, checked and normalised (lower-case, only the known roles) — or a bad request. */
    public static ObjectNode validate(final JsonNode palettes) {
        if (palettes == null || !palettes.isObject()) {
            throw ApiErrors.badRequest("design.invalidColor");
        }
        final ObjectNode result = JsonNodeFactory.instance.objectNode();
        for (final String variant : VARIANTS) {
            final JsonNode colors = palettes.get(variant);
            if (!REQUIRED.contains(variant) && (colors == null || colors.isNull())) {
                continue;
            }
            final ObjectNode checked = checked(colors, false);
            result.set(variant, checked);
            final JsonNode high = palettes.get(variant + HIGH);
            if (high != null && !high.isNull()) {
                final ObjectNode checkedHigh = checked(high, true);
                result.set(variant + HIGH, checkedHigh);
            }
        }
        return result;
    }

    /** One palette: every role a colour, every pair with enough contrast (high contrast: CHECK.highMinimum()). */
    private static ObjectNode checked(final JsonNode colors, final boolean high) {
        final ObjectNode normalized = JsonNodeFactory.instance.objectNode();
        for (final String role : CHECK.roles()) {
            final String value = colors == null ? null : colors.path(role).asText(null);
            if (!isColor(value)) {
                throw ApiErrors.badRequest("design.invalidColor");
            }
            normalized.put(role, value.toLowerCase());
        }
        for (final Pair pair : CHECK.pairs()) {
            final double minimum = high ? CHECK.highMinimum() : pair.minimum();
            if (contrast(normalized.get(pair.foreground()).asText(), normalized.get(pair.background()).asText()) < minimum) {
                throw ApiErrors.badRequest("design.lowContrast");
            }
        }
        return normalized;
    }

    /** Whether stored palettes are still fine (else the design falls back to a preset colour). */
    public static boolean isValid(final JsonNode palettes) {
        try {
            validate(palettes);
            return true;
        } catch (final RuntimeException e) {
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
        final StringBuilder css = new StringBuilder("/* Own colour of the website, Material 3, WCAG AA checked. */\n:root {\n");
        appendRoles(css, checked.get(key), "    ");
        css.append("}\n");
        final JsonNode high = checked.get(key + HIGH);
        if (high != null) {
            css.append("\n@media (prefers-contrast: more) {\n    :root {\n");
            appendRoles(css, high, "        ");
            css.append("    }\n}\n");
        }
        return css.toString();
    }

    private static void appendRoles(final StringBuilder css, final JsonNode colors, final String indent) {
        for (final String role : CHECK.roles()) {
            css.append(indent).append("--md-sys-color-").append(role.replaceAll("([A-Z])", "-$1").toLowerCase()).append(": ")
                    .append(colors.get(role).asText()).append(";\n");
        }
    }

    static double contrast(final String a, final String b) {
        final double first = luminance(a);
        final double second = luminance(b);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    private static double luminance(final String hex) {
        final double[] channels = new double[3];
        for (int i = 0; i < 3; i++) {
            final double c = Integer.parseInt(hex.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            channels[i] = c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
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
            return new Check(List.copyOf(roles), List.copyOf(pairs), json.get("highMinimum").asDouble());
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
