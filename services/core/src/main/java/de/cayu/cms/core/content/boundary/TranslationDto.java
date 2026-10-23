package de.cayu.cms.core.content.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Texts of a page in one language view. {@code slug} is required for languages and must be empty for the
 * easy-language variant (which uses the slug of its language) — checked by the service.
 */
public record TranslationDto(
        @Size(max = 200) @Pattern(regexp = PageConstraints.SLUG) String slug,
        @NotBlank @Size(max = 255) String title,
        @Size(max = 500) String description
) {
}
