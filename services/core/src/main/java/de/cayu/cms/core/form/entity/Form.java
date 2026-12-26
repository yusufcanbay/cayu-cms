package de.cayu.cms.core.form.entity;

import tools.jackson.databind.JsonNode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.entity.UuidEntity;

/**
 * A form (contact, appointment request …). {@code definition} = fields with texts per view, consent page, button
 * text, thank-you text. Submissions are never stored: mailed to {@code recipientEmail} — or, with a {@link FormWebhook},
 * sent there as signed JSON; if the webhook does not answer, mailed with a note.
 */
@Entity
@Table(name = "form")
public class Form extends UuidEntity {

    @Column(length = 100, nullable = false)
    private String name;

    // null: no address yet, or the answers go to an endpoint only (an agreed exception, V1__init.sql) — a page with such a form needs one of both to go online
    @Column(name = "recipient_email", length = TextRules.EMAIL_LENGTH)
    private String recipientEmail;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private JsonNode definition;

    public String getName() { return this.name; }
    public void setName(final String name) { this.name = name; }
    public String getRecipientEmail() { return this.recipientEmail; }
    public void setRecipientEmail(final String recipientEmail) { this.recipientEmail = recipientEmail; }
    public JsonNode getDefinition() { return this.definition; }
    public void setDefinition(final JsonNode definition) { this.definition = definition; }
}
