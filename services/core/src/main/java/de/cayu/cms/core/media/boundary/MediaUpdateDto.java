package de.cayu.cms.core.media.boundary;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Name and alternative texts (per language view) of a medium.
 */
public record MediaUpdateDto(
        @NotBlank @Size(max = 255) String fileName,
        @NotNull @Size(max = 20)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Size(max = 300) String> altTexts
) {
}
