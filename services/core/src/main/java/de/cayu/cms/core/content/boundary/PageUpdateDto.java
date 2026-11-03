package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Saves the draft — the complete set of language views. {@code version} must match the stored version,
 * otherwise someone else saved in between. {@code postDate}: posts only, null = keep the current date.
 */
public record PageUpdateDto(
        @NotEmpty @Size(max = PageConstraints.MAX_TRANSLATIONS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Valid TranslationDto> translations,
        @NotNull JsonNode content,
        LocalDate postDate,
        @NotNull Long version
) {
}
