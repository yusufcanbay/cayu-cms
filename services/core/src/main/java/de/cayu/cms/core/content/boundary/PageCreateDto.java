package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.content.entity.PageType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * New page. {@code language} defaults to {@code "de"}, {@code content} to an empty block list.
 */
public record PageCreateDto(
        @NotNull PageType type,
        @NotBlank @Size(max = 200) @Pattern(regexp = PageConstraints.SLUG) String slug,
        @Size(max = 10) @Pattern(regexp = PageConstraints.LANGUAGE) String language,
        @NotBlank @Size(max = 255) String title,
        @Size(max = 500) String description,
        JsonNode content
) {
}
