package de.cayu.cms.core.setting.boundary;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Site-wide settings: name, languages (the default is always included; easy language only for enabled
 * languages) and theme. {@code footerText}: the short text in the footer with columns, per language view — null keeps
 * the saved one (the settings page does not send it; it is typed in the footer). {@code searchEngines}: whether search engines may
 * take up the website (robots.txt, {@code noindex} on every page) — null keeps the saved one (templates and imports do not touch it).
 */
public record SiteSettingsDto(
        @NotBlank @Size(max = SiteSettingsDto.MAX_NAME) String name,
        @NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String defaultLanguage,
        @Size(max = Languages.MAX_LANGUAGES) List<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String> languages,
        @Size(max = Languages.MAX_LANGUAGES) List<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String> easyLanguages,
        @Size(max = Languages.MAX_VIEWS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @Size(max = SiteSettingsDto.MAX_FOOTER_TEXT) String> footerText,
        Boolean searchEngines
) {

    /** Longest name of a website (characters). */
    public static final int MAX_NAME = 100;

    /** Longest text of the footer with columns (characters) — a few sentences beside the columns. */
    public static final int MAX_FOOTER_TEXT = 500;
}
