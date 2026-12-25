package de.cayu.cms.core.form.boundary;

import tools.jackson.databind.JsonNode;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * Name (also the mail subject — one line), recipient (empty: none yet, or only an endpoint), definition (see FormDefinition).
 */
public record FormSaveDto(
        @NotBlank @Size(max = FormSaveDto.MAX_NAME) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @Size(max = TextRules.EMAIL_LENGTH) @Email @Pattern(regexp = TextRules.NO_SPACE_OR_EMPTY) String recipientEmail,
        @NotNull JsonNode definition
) {

    /** Longest name of a form (characters) — it is the subject of its mails. */
    public static final int MAX_NAME = 100;
}
