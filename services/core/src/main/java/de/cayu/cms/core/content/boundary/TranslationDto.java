package de.cayu.cms.core.content.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Texts of a page in one language view. {@code slug} is required for languages and must be empty for the
 * easy-language variant (which uses the slug of its language) — checked by the service.
 */
public record TranslationDto(
        @Size(max = TranslationDto.MAX_SLUG) @Pattern(regexp = PageConstraints.SLUG) String slug,
        @NotBlank @Size(max = TranslationDto.MAX_TITLE) String title,
        @Size(max = TranslationDto.MAX_DESCRIPTION) String description
) {

    /** Longest address of a page (characters). */
    public static final int MAX_SLUG = 200;

    /** Longest title of a page (characters). */
    public static final int MAX_TITLE = 255;

    /** Longest description of a page for search engines (characters) — they show about 160. */
    public static final int MAX_DESCRIPTION = 500;
}
