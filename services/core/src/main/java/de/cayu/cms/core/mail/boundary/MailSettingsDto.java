package de.cayu.cms.core.mail.boundary;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * The mail server for the mails of the forms. {@code security}: {@code starttls} (usually port 587) or {@code tls}
 * (usually 465) — never unencrypted. {@code password} is only sent, never returned: null keeps the stored one, ""
 * removes it; {@code hasPassword} says whether one is there. Read only: {@code source} ({@code admin} = set here,
 * {@code installation} = from the installation, CAYU_SMTP_*) and {@code testMode} (CAYU_MAIL_MOCK: mails only in the log).
 */
public record MailSettingsDto(
        // a host name: letters, digits, "." and "-", not starting or ending with "." or "-", at most 253 characters —
        // "smtp.example.de" ✓, "localhost" ✓, "-smtp.de" ✗, "smtp.de;rm" ✗
        @NotNull @Pattern(regexp = "^[A-Za-z0-9]([A-Za-z0-9.-]{0,251}[A-Za-z0-9])?$") String host,
        @Min(1) @Max(MailSettingsDto.HIGHEST_PORT) Integer port,
        @NotNull @Pattern(regexp = "^(starttls|tls)$") String security,
        @Size(max = TextRules.EMAIL_LENGTH) String username,
        @Size(max = SecretBox.MAX_SECRET) String password,
        @NotNull @Pattern(regexp = TextRules.EMAIL) String from,
        Boolean hasPassword,
        String source,
        Boolean testMode
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public MailSettingsDto {
        port = port != null ? port : 0;
        hasPassword = Boolean.TRUE.equals(hasPassword);
        testMode = Boolean.TRUE.equals(testMode);
    }

    /** Highest port of TCP (16 bits, RFC 9293). */
    public static final int HIGHEST_PORT = 65535;
}
