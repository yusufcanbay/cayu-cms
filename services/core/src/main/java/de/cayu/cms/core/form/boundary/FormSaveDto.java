package de.cayu.cms.core.form.boundary;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * Name (also the mail subject — one line), recipient, definition (see FormDefinition).
 */
public record FormSaveDto(
        @NotBlank @Size(max = 100) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @NotBlank @Size(max = 254) @Email @Pattern(regexp = TextRules.NO_SPACE) String recipientEmail,
        @NotNull JsonNode definition
) {
}
