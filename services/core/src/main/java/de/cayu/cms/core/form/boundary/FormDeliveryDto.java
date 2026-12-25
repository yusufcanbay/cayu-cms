package de.cayu.cms.core.form.boundary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * Where the answers of a form go: {@code webhookUrl} null = by mail to the recipient; set = as signed JSON there (and
 * by mail with a note if it does not answer). Read only: {@code secret} (the key the receiver checks the signature with)
 * and {@code allowsPrivate} (the installation allows webhooks into its own network, also over http).
 */
public record FormDeliveryDto(
        @Size(max = TextRules.URL_LENGTH) String webhookUrl,
        @Valid WebhookAuthDto auth,
        String secret,
        Boolean allowsPrivate
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public FormDeliveryDto {
        allowsPrivate = Boolean.TRUE.equals(allowsPrivate);
    }

}
