package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.Languages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Saves the draft — the complete set of language views. {@code version} must match the stored version,
 * otherwise someone else saved in between.
 */
public record PageUpdateDto(
        @NotEmpty @Size(max = PageConstraints.MAX_TRANSLATIONS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Valid TranslationDto> translations,
        @NotNull JsonNode content,
        @NotNull Long version
) {
}
