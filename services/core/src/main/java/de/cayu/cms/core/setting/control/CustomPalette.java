package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.ws.rs.BadRequestException;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.publish.control.SiteAssets;
import de.cayu.cms.core.setting.boundary.Background;
import de.cayu.cms.core.setting.boundary.Scheme;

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
    /** Own colours saved before "brand" existed have only these two — still fine, "brand" then shows "calm". */
    private static final Set<Scheme> REQUIRED = EnumSet.of(Scheme.CALM, Scheme.VIVID);
    private static final String HIGH = "High";
    /** The colours of the page itself, in CSS. */
    private static final String ROOT = ":root";
    /** A colour that is no {@code #rrggbb}, or palettes not made from it. */
    private static final String INVALID_COLOR = "design.invalidColor";
    /** A colour as #rrggbb (see TextRules.HEX_COLOR). */
    private static final Pattern HEX = Pattern.compile(TextRules.HEX_COLOR);
    private static final Check CHECK = Resources.readGenerated(SiteAssets.resource(SiteAssets.COLORS + "check.json"), Check.class);

    /** A pair of roles and the contrast it needs — in check.json as {@code ["onPrimary", "primary", 4.5]}. */
    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    private record Pair(String foreground, String background, double minimum) {
    }

    /** check.json as the palette script writes it; the names of the fields are those of the file. */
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
        for (final Scheme scheme : Scheme.values()) {
            final String variant = scheme.key();
            final JsonNode colors = palettes.get(variant);
            if (!REQUIRED.contains(scheme) && (colors == null || colors.isNull())) {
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
                final String value = surfaces.path(role).asString(null);
                if (!isColor(value)) {
                    throw ApiErrors.badRequest(INVALID_COLOR);
                }
                normalized.put(role, value.toLowerCase(Locale.ROOT));
                merged.put(role, value.toLowerCase(Locale.ROOT));
            }
            checkPairs(merged, high);
            result.set(key + "-" + background, normalized);
        }
    }

    /** One palette: every role a colour, every pair with enough contrast (high contrast: CHECK.highMinimum()). */
    private static ObjectNode checked(final JsonNode colors, final boolean high) {
        final ObjectNode normalized = JsonNodeFactory.instance.objectNode();
        for (final String role : CHECK.roles()) {
            final String value = colors == null ? null : colors.path(role).asString(null);
            if (!isColor(value)) {
                throw ApiErrors.badRequest(INVALID_COLOR);
            }
            normalized.put(role, value.toLowerCase(Locale.ROOT));
        }
        checkPairs(normalized, high);
        return normalized;
    }

    private static void checkPairs(final ObjectNode colors, final boolean high) {
        for (final Pair pair : CHECK.pairs()) {
            final double minimum = high ? CHECK.highMinimum() : pair.minimum();
            if (contrast(colors.get(pair.foreground()).asString(), colors.get(pair.background()).asString()) < minimum) {
                throw ApiErrors.badRequest("design.lowContrast");
            }
        }
    }

    /** Whether stored palettes are still fine (else the design falls back to a preset colour). */
    public static boolean isValid(final JsonNode palettes) {
        // no own colour: nothing is wrong
        if (palettes == null || palettes.isNull()) {
            return false;
        }
        try {
            validate(palettes);
            return true;
        } catch (final BadRequestException _) {
            Log.warnf("the own colour of the website is not usable (stored palettes incomplete or with too little contrast): a preset colour is shown");
            return false;
        }
    }

    /**
     * {@code :root { --md-sys-color-…: #…; }} of one variant, plus its high contrast palette for
     * {@code prefers-contrast: more} when there is one — only checked hex values end up here.
     */
    public static String css(final JsonNode palettes, final Scheme scheme) {
        final ObjectNode checked = validate(palettes);
        final String key = checked.has(scheme.key()) ? scheme.key() : Scheme.CALM.key();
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
                appendBlock(css, "." + Background.CLASS_PREFIX + background, surfaces, CHECK.surfaceRoles(), indent);
            }
        }
    }

    private static void appendBlock(final StringBuilder css, final String selector, final JsonNode colors, final List<String> roles,
                                    final String indent) {
        css.append(indent).append(selector).append(" {\n");
        for (final String role : roles) {
            // "onPrimaryContainer" → "on-primary-container": "-" before each capital
            css.append(indent).append("    --md-sys-color-").append(role.replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT)).append(": ")
                    .append(colors.get(role).asString()).append(";\n");
        }
        css.append(indent).append("}\n");
    }

    /**
     * Contrast ratio of two colours as WCAG 2 defines it (https://www.w3.org/TR/WCAG21/#dfn-contrast-ratio): the brighter
     * luminance divided by the darker one, both plus 0.05. The result goes from 1 (the same colour, e.g. white on white) to
     * 21 (black on white: (1 + 0.05) / (0 + 0.05)). Which colour is text and which is background does not matter.
     * WCAG AA asks for 4.5 for normal text and 3 for large text and icons, AAA (our high contrast variants) for 7.
     * The 0.05 stands for the light a screen reflects from the room: without it black would have a luminance of 0 and the
     * ratio against black would be endless.
     */
    static double contrast(final String foreground, final String background) {
        final double first = luminance(foreground);
        final double second = luminance(background);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    /**
     * Relative luminance of a colour {@code #rrggbb} as WCAG 2 defines it (https://www.w3.org/TR/WCAG21/#dfn-relative-luminance):
     * how bright the eye sees it, from 0 (black) to 1 (white). Two steps:
     * <ol>
     * <li>Each channel (red, green, blue) from 0–255 to 0–1, then back from sRGB to linear light. sRGB stores dark tones
     * finer than bright ones (a curve with the power 2.4), so a stored 0.5 is only about 0.21 of the light. Below 0.03928
     * the curve is a straight line (divided by 12.92) — the sRGB standard does it like this so that the darkest values do
     * not end in a steep jump. 0.055 and 1.055 shift the curve so that both parts meet there.</li>
     * <li>The three channels weighted by how bright the eye sees them: green most (0.7152), red less (0.2126), blue hardly
     * (0.0722) — together exactly 1, so white gives 1. That is why yellow text on white is hard to read, but blue text
     * on white is easy.</li>
     * </ol>
     * Example: {@code #767676} → channel 118 / 255 = 0.463 → linear 0.181 → luminance 0.181 (grey: all channels the same);
     * against white (1 + 0.05) / (0.181 + 0.05) = 4.54, just enough for WCAG AA.
     */
    private static double luminance(final String hex) {
        final double[] channels = new double[3];
        for (int index = 0; index < 3; index++) {
            // "#rrggbb": characters 1–2 red, 3–4 green, 5–6 blue, each a hex number 0–255
            final double value = Integer.parseInt(hex.substring(1 + 2 * index, 3 + 2 * index), 16) / 255.0;
            channels[index] = value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

}
