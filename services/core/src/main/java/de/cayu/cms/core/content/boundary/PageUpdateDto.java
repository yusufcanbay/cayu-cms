package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Saves the draft. {@code version} must match the stored version, otherwise someone else saved in between.
 */
public record PageUpdateDto(
        @NotBlank @Size(max = 200) @Pattern(regexp = PageConstraints.SLUG) String slug,
        @NotBlank @Size(max = 10) @Pattern(regexp = PageConstraints.LANGUAGE) String language,
        @NotBlank @Size(max = 255) String title,
        @Size(max = 500) String description,
        @NotNull JsonNode content,
        @NotNull Long version
) {
}
