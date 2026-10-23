package de.cayu.cms.core.form.entity;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.common.UuidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A form (contact, appointment request …). {@code definition} = fields with texts per view, consent page, button
 * text, thank-you text. Submissions are mailed to {@code recipientEmail} and never stored.
 */
@Entity
@Table(name = "form")
public class Form extends UuidEntity {

    @Column(length = 100, nullable = false)
    private String name;

    @Column(name = "recipient_email", length = 254, nullable = false)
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
