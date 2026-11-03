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
        @NotBlank @Size(max = 100) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @NotBlank @Size(max = 254) @Email @Pattern(regexp = TextRules.NO_SPACE) String recipientEmail,
        @Size(max = 1000) String webhookUrl,
        @Valid WebhookAuthDto auth,
        String secret,
        boolean allowsPrivate
) {
}
