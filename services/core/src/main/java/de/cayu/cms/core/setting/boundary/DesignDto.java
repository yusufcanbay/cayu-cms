package de.cayu.cms.core.setting.boundary;

import tools.jackson.databind.JsonNode;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.setting.control.CustomPalette;

/**
 * Look of the website. {@code color} = key of a checked palette ({@code design-system/css/colors/<key>.css}), {@code scheme} = its variant,
 * {@code theme} = one of the themes that come with CaYu (missing: the default one). The other choices are fixed lists ({@link DesignChoice}).
 * An own colour: {@code color = "custom"}, {@code customColor} = the chosen colour, {@code customPalettes} = both
 * variants computed from it by the admin ({@code {"calm": {"primary": "#…", …}, "vivid": {…}}}, checked by
 * CustomPalette). They stay stored when another colour is chosen, so the own colour is still there. With an
 * {@code accentColor} (a second colour for the accent tiles) the admin computes the palettes of a preset colour the same
 * way. {@code stickyHeader} = the header stays at the top while scrolling (on wide screens only). {@code contactBar} = a
 * narrow bar above the header with phone and mail of the main address and a link to the opening hours (ticket #24; off by default). {@code width} = how wide the pages may get on
 * large screens (missing: as before). {@code headerTone} = the colour of the header with the menu, whatever the background (missing: as the theme draws it).
 * {@code headerOnPhoto} = see-through instead on pages that start with a photo over the whole width (missing: off, see SiteRenderer).
 */
public record DesignDto(
        @NotNull @Pattern(regexp = COLOR_KEY) String color,
        Scheme scheme,
        @NotNull Corners corners,
        @NotNull Font font,
        @NotNull Nav nav,
        UUID logoId,
        Boolean showName,
        // name of a style (a folder of that name): small letters, digits, "-" — "klar" ✓, "../klar" ✗
        @Pattern(regexp = "^[a-z0-9-]{1,50}$") String theme,
        @Pattern(regexp = TextRules.HEX_COLOR) String customColor,
        JsonNode customPalettes,
        Background background,
        @Pattern(regexp = TextRules.HEX_COLOR) String accentColor,
        Portraits portraits,
        Boolean stickyHeader,
        Boolean contactBar,
        Footer footer,
        Width width,
        HeaderTone headerTone,
        Boolean headerOnPhoto
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public DesignDto {
        showName = Boolean.TRUE.equals(showName);
        stickyHeader = Boolean.TRUE.equals(stickyHeader);
        contactBar = Boolean.TRUE.equals(contactBar);
        headerOnPhoto = Boolean.TRUE.equals(headerOnPhoto);
    }


    /** Name of a colour palette (a file of that name): 2 to 20 small letters — "ocean" ✓, "Ocean" ✗, "../x" ✗. */
    public static final String COLOR_KEY = "^[a-z]{2,20}$";

    public static final DesignDto DEFAULT = new DesignDto("blue", Scheme.CALM, Corners.ROUNDED, Font.ROBOTO, Nav.TOP, null, true, "klar",
            null, null, Background.TINTED, null, Portraits.THEME, false, false, Footer.SIMPLE, Width.NORMAL, HeaderTone.THEME, false);

    /** Palettes computed by the admin are in use: an own colour, or a second colour for the accent. */
    public boolean usesComputedPalettes() {
        return this.customPalettes != null && (CustomPalette.KEY.equals(this.color) || this.accentColor != null);
    }
}
