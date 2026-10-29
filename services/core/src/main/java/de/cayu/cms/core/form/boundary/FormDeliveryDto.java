package de.cayu.cms.core.form.boundary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

/**
 * Where the answers of a form go: {@code webhookUrl} null = by mail to the recipient; set = as signed JSON there (and
 * by mail with a note if it does not answer). Read only: {@code secret} (the key the receiver checks the signature with)
 * and {@code allowsPrivate} (the installation allows webhooks into its own network, also over http).
 */
public record FormDeliveryDto(
        @Size(max = 1000) String webhookUrl,
        @Valid WebhookAuthDto auth,
        String secret,
        boolean allowsPrivate
) {
}
