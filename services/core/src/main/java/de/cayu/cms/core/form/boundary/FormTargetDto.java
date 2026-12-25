package de.cayu.cms.core.form.boundary;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * A target of a form ("Praxis Nord", "Praxisflow"): its mail address and an optional webhook. Read only: {@code id},
 * {@code secret} (the key of the webhook's signature) and {@code allowsPrivate} (the installation allows its network).
 */
public record FormTargetDto(
        UUID id,
        @NotBlank @Size(max = FormTargetDto.MAX_NAME) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @NotBlank @Size(max = TextRules.EMAIL_LENGTH) @Email @Pattern(regexp = TextRules.NO_SPACE) String recipientEmail,
        @Size(max = TextRules.URL_LENGTH) String webhookUrl,
        @Valid WebhookAuthDto auth,
        String secret,
        Boolean allowsPrivate
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public FormTargetDto {
        allowsPrivate = Boolean.TRUE.equals(allowsPrivate);
    }

    /** Longest name of a target (characters) — people choose it from a list in the form. */
    public static final int MAX_NAME = 100;
}
