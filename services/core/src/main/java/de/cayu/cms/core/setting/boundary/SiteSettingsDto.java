package de.cayu.cms.core.setting.boundary;

import de.cayu.cms.core.common.Languages;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Site-wide settings: name, languages (the default is always included; easy language only for enabled
 * languages) and theme.
 */
public record SiteSettingsDto(
        @NotBlank @Size(max = 100) String name,
        @NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String defaultLanguage,
        @Size(max = 10) List<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String> languages,
        @Size(max = 10) List<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String> easyLanguages,
        @Pattern(regexp = "^[a-z0-9-]{1,50}$") String theme
) {
}
