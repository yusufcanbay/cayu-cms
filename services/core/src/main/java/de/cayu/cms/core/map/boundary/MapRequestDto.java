package de.cayu.cms.core.map.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Address to show on the map, and the language the address search should answer in.
 */
public record MapRequestDto(
        @NotBlank @Size(max = 300) String address,
        @Pattern(regexp = Languages.KEY_PATTERN) String language
) {
}
