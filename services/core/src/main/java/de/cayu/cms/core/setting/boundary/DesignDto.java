package de.cayu.cms.core.setting.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Look of the website. {@code color} = key of a checked palette ({@code design-system/css/colors/<key>.css}),
 * {@code scheme} = its Material 3 variant: {@code calm} (Tonal Spot, default) or {@code vivid} (Vibrant,
 * {@code <key>-vivid.css}), {@code theme} = one of the themes that come with CaYu (missing: the default one).
 */
public record DesignDto(
        @NotNull @Pattern(regexp = "^[a-z]{2,20}$") String color,
        @Pattern(regexp = "^(calm|vivid)$") String scheme,
        @NotNull @Pattern(regexp = "^(rounded|soft|square)$") String corners,
        @NotNull @Pattern(regexp = "^(roboto|system)$") String font,
        @NotNull @Pattern(regexp = "^(top|centered|side|hamburger)$") String nav,
        UUID logoId,
        boolean showName,
        @Pattern(regexp = "^[a-z0-9-]{1,50}$") String theme
) {

    public static final DesignDto DEFAULT = new DesignDto("blue", "calm", "rounded", "roboto", "top", null, true, "klar");
}
