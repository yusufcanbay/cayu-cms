package de.cayu.cms.core.content.boundary;

import tools.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;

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
 * {@code areaPage}: for people with areas (AreaService) the page of their area the new one goes below in the menu; else unused.
 */
public record PageCreateDto(
        @NotNull PageType type,
        @NotEmpty @Size(max = Languages.MAX_VIEWS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Valid TranslationDto> translations,
        JsonNode content,
        // name of a page template: small letters, digits, "-" — "kontakt" ✓, an id ✓, "../x" ✗
        @Size(max = PageCreateDto.MAX_TEMPLATE) @Pattern(regexp = "^[a-z0-9-]+$") String template,
        UUID areaPage
) {

    /** Longest name of a page template: an own one is named by its id (UUID, RFC 9562: 36 characters), the built-in words are shorter. */
    public static final int MAX_TEMPLATE = 36;
}
