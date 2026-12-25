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
        @NotBlank @Size(max = MediaUpdateDto.MAX_FILE_NAME) String fileName,
        @NotNull @Size(max = Languages.MAX_VIEWS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Size(max = MediaUpdateDto.MAX_ALT_TEXT) String> altTexts
) {

    /** Longest alternative text of an image (characters) — a short description for screen readers, not a caption. */
    public static final int MAX_ALT_TEXT = 300;

    /** Longest file name (characters) — the limit of the usual file systems. */
    public static final int MAX_FILE_NAME = 255;
}
