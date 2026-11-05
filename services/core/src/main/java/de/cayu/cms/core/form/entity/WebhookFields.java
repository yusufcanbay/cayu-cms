package de.cayu.cms.core.form.entity;

import java.util.UUID;

/**
 * The webhook of a form or of one of its targets: address, key for the signature and sign-in (both sealed). One interface, so that the rules for
 * them — above all that a saved secret only stays for the same server — are written once ({@code WebhookSettings}), not once per entity.
 */
public interface WebhookFields {

    UUID getId();

    String getWebhookUrl();

    void setWebhookUrl(String webhookUrl);

    String getWebhookSecret();

    void setWebhookSecret(String webhookSecret);

    String getWebhookAuth();

    void setWebhookAuth(String webhookAuth);
}
