package de.cayu.cms.core.footer.control;

import tools.jackson.databind.JsonNode;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.setting.boundary.DesignChoice;

/**
 * The colour of the footer, chosen in the editor's footer panel and online with the footer: light like the page and its style (default, stored by
 * leaving it out), dark — the M3 inverse surface with light text closes the page like a frame — or pure black with white text. The palette script checks the dark pairs in every
 * palette (inverseOnSurface and inversePrimary on inverseSurface).
 */
public enum FooterTone implements DesignChoice {
    LIGHT,
    DARK,
    // pure black with white text, whatever the palette — the strongest frame (21:1)
    BLACK;

    /** The tone of a stored footer (draft, online or of a template) — light when missing or unknown, as every footer before it could be chosen. */
    public static FooterTone of(final JsonNode footer) {
        return DesignChoice.read(footer, FooterJson.TONE, LIGHT);
    }

    /** The tone as the editor sends it — missing is light; refused unless one of the tones. */
    /** The modifier of the footer's class on the website ({@code cayu-footer--dark}), empty for light — it needs none. */
    public String modifier() {
        return switch (this) {
            // light is the footer as the theme makes it
            case LIGHT -> "";
            case DARK, BLACK -> this.key();
        };
    }

    public static FooterTone checked(final JsonNode tone, final String invalid) {
        if (tone.isMissingNode() || tone.isNull()) {
            return LIGHT;
        }
        for (final FooterTone choice : values()) {
            if (choice.key().equals(tone.asString(null))) {
                return choice;
            }
        }
        throw ApiErrors.badRequest(invalid);
    }
}
