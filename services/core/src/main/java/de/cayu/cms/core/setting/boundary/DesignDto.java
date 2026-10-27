package de.cayu.cms.core.setting.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Look of the website. {@code color} = key of a checked palette ({@code design-system/css/colors/<key>.css}),
 * {@code scheme} = its Material 3 variant: {@code calm} (Tonal Spot, default), {@code vivid} (Vibrant,
 * {@code <key>-vivid.css}) or {@code brand} (Fidelity — the colour itself on tiles, {@code <key>-brand.css}), {@code theme} = one of the themes that come with CaYu (missing: the default one).
 * An own colour: {@code color = "custom"}, {@code customColor} = the chosen colour, {@code customPalettes} = both
 * variants computed from it by the admin ({@code {"calm": {"primary": "#…", …}, "vivid": {…}}}, checked by
 * CustomPalette). They stay stored when another colour is chosen, so the own colour is still there.
 */
public record DesignDto(
        @NotNull @Pattern(regexp = "^[a-z]{2,20}$") String color,
        @Pattern(regexp = "^(calm|vivid|brand)$") String scheme,
        @NotNull @Pattern(regexp = "^(rounded|soft|square)$") String corners,
        @NotNull @Pattern(regexp = "^(roboto|system|atkinson|nunito|inter|source|elegant|barlow)$") String font,
        @NotNull @Pattern(regexp = "^(top|centered|side|hamburger)$") String nav,
        UUID logoId,
        boolean showName,
        @Pattern(regexp = "^[a-z0-9-]{1,50}$") String theme,
        @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String customColor,
        JsonNode customPalettes
) {

    public static final DesignDto DEFAULT = new DesignDto("blue", "calm", "rounded", "roboto", "top", null, true, "klar",
            null, null);
}
