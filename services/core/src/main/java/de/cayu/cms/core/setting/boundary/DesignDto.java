package de.cayu.cms.core.setting.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * Look of the website. {@code color} = key of a checked palette ({@code design-system/css/colors/<key>.css}).
 */
public record DesignDto(
        @NotNull @Pattern(regexp = "^[a-z]{2,20}$") String color,
        @NotNull @Pattern(regexp = "^(rounded|soft|square)$") String corners,
        @NotNull @Pattern(regexp = "^(roboto|system)$") String font,
        @NotNull @Pattern(regexp = "^(top|centered|side|hamburger)$") String nav,
        UUID logoId,
        boolean showName
) {

    public static final DesignDto DEFAULT = new DesignDto("blue", "rounded", "roboto", "top", null, true);
}
