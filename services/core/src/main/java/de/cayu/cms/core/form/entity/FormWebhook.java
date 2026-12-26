package de.cayu.cms.core.form.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import de.cayu.cms.core.entity.MainEntity;

/**
 * Where the answers of a form go instead of by mail — one row per form that has a webhook, none: by mail. Apart from {@link Form}, because it is saved
 * on its own beside the form in the same page of the admin: saving it must not look like somebody else's change of the form.
 */
@Entity
@Table(name = "form_webhook")
public class FormWebhook extends MainEntity implements WebhookFields {

    @Id
    @Column(name = "form_id")
    private UUID formId;

    @Column(name = "url", length = 1000, nullable = false)
    private String webhookUrl;

    /** Sealed (SecretBox) — the key the webhook's receiver checks the signature with. */
    @Column(name = "secret", nullable = false)
    private String webhookSecret;

    /** Sealed (SecretBox) JSON — how CaYu signs in at the webhook ({@code WebhookAuth}); null: no sign-in. */
    @Column(name = "auth")
    private String webhookAuth;

    /** Not set up yet: without an address, so not to be stored like this. */
    public static FormWebhook emptyFor(final UUID formId) {
        final FormWebhook webhook = new FormWebhook();
        webhook.formId = formId;
        return webhook;
    }

    /** A form has one webhook at most: it goes by the id of its form. */
    @Override
    public UUID getId() { return this.formId; }
    public UUID getFormId() { return this.formId; }
    @Override
    public String getWebhookUrl() { return this.webhookUrl; }
    @Override
    public void setWebhookUrl(final String webhookUrl) { this.webhookUrl = webhookUrl; }
    @Override
    public String getWebhookSecret() { return this.webhookSecret; }
    @Override
    public void setWebhookSecret(final String webhookSecret) { this.webhookSecret = webhookSecret; }
    @Override
    public String getWebhookAuth() { return this.webhookAuth; }
    @Override
    public void setWebhookAuth(final String webhookAuth) { this.webhookAuth = webhookAuth; }
}
