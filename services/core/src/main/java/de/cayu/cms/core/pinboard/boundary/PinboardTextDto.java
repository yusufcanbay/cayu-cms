package de.cayu.cms.core.pinboard.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.pinboard.entity.PinboardText;

/** Title and text of a note in one language view — a view has both or is left out. */
public record PinboardTextDto(
        @NotBlank @Size(max = PinboardText.MAX_TITLE) @Pattern(regexp = TextRules.ONE_LINE) String title,
        @NotBlank @Size(max = PinboardText.MAX_TEXT) String text
) {
}
