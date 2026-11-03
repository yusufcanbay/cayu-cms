package de.cayu.cms.core.mail.boundary;

import de.cayu.cms.core.common.TextRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** A test mail: the mail server as typed in the admin (not saved yet) and who gets the test mail. */
public record MailTestDto(
        @NotNull @Valid MailSettingsDto settings,
        @NotNull @Pattern(regexp = TextRules.EMAIL) String to
) {
}
