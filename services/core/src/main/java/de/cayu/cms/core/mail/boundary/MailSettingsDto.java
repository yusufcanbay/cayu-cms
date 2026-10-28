package de.cayu.cms.core.mail.boundary;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The mail server for the mails of the forms. {@code security}: {@code starttls} (usually port 587) or {@code tls}
 * (usually 465) — never unencrypted. {@code password} is only sent, never returned: null keeps the stored one, ""
 * removes it; {@code hasPassword} says whether one is there. Read only: {@code source} ({@code admin} = set here,
 * {@code installation} = from the installation, CAYU_SMTP_*) and {@code testMode} (CAYU_MAIL_MOCK: mails only in the log).
 */
public record MailSettingsDto(
        @NotNull @Pattern(regexp = "^[A-Za-z0-9]([A-Za-z0-9.-]{0,251}[A-Za-z0-9])?$") String host,
        @Min(1) @Max(65535) int port,
        @NotNull @Pattern(regexp = "^(starttls|tls)$") String security,
        @Size(max = 254) String username,
        @Size(max = 500) String password,
        @NotNull @Pattern(regexp = "^[^@\\s]{1,64}@[^@\\s]{1,189}\\.[^@\\s]{2,}$") String from,
        boolean hasPassword,
        String source,
        boolean testMode
) {
}
