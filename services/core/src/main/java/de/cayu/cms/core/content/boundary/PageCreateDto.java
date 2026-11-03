package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.entity.PageType;

/**
 * New page. Key of {@code translations} = language view ({@code "de"}, {@code "de-x-easy"}, …);
 * {@code content} defaults to the blocks of {@code template} (built-in word or own UUID), else an empty block list.
 */
public record PageCreateDto(
        @NotNull PageType type,
        @NotEmpty @Size(max = PageConstraints.MAX_TRANSLATIONS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Valid TranslationDto> translations,
        JsonNode content,
        // name of a page template: small letters, digits, "-" — "kontakt" ✓, an id ✓, "../x" ✗
        @Size(max = 36) @Pattern(regexp = "^[a-z0-9-]+$") String template
) {
}
