package de.cayu.cms.core.form.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.entity.UuidEntity;

/**
 * Another target of a form besides its own (e.g. "Praxis Nord", "Praxisflow"), chosen by a page at its form block.
 * A mail address — and an optional webhook ({@code webhookSecret} sealed), mailed to the address when it does not answer.
 */
@Entity
@Table(name = "form_target")
public class FormTarget extends UuidEntity implements WebhookFields {

    @Column(name = "form_id", nullable = false)
    private UUID formId;

    @Column(length = 100, nullable = false)
    private String name;

    @Column(name = "recipient_email", length = TextRules.EMAIL_LENGTH, nullable = false)
    private String recipientEmail;

    @Column(name = "webhook_url", length = 1000)
    private String webhookUrl;

    @Column(name = "webhook_secret")
    private String webhookSecret;

    /** Sealed (SecretBox) JSON — how CaYu signs in at the webhook ({@code WebhookAuth}); null: no sign-in. */
    @Column(name = "webhook_auth")
    private String webhookAuth;

    public UUID getFormId() { return this.formId; }
    public void setFormId(final UUID formId) { this.formId = formId; }
    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public String getRecipientEmail() { return this.recipientEmail; }
    public void setRecipientEmail(final String recipientEmail) { this.recipientEmail = recipientEmail; }
    public String getWebhookUrl() { return this.webhookUrl; }
    public void setWebhookUrl(final String webhookUrl) { this.webhookUrl = webhookUrl; }
    public String getWebhookSecret() { return this.webhookSecret; }
    public void setWebhookSecret(final String webhookSecret) { this.webhookSecret = webhookSecret; }
    public String getWebhookAuth() { return this.webhookAuth; }
    public void setWebhookAuth(final String webhookAuth) { this.webhookAuth = webhookAuth; }
}
