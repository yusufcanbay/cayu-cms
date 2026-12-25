package de.cayu.cms.core.health.boundary;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * Where the mails of a warning go (Settings → Mail): {@code to}, empty = to the mail address of the website's main address, which
 * {@code defaultTo} shows (read only; null while the website has none).
 */
public record WarningsDto(
        @Size(max = TextRules.EMAIL_LENGTH) @Pattern(regexp = TextRules.EMAIL_OR_EMPTY) String to,
        String defaultTo
) {
}
