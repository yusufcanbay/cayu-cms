package de.cayu.cms.core.auth.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import de.cayu.cms.core.common.TextRules;

/** A person's mail address, freely given (table user_mail, V8) — for the mails of the review (ticket #8). */
@Entity
@Table(name = "user_mail")
public class UserMail {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "address", length = TextRules.EMAIL_LENGTH, nullable = false)
    private String address;

    public static UserMail of(final UUID userId, final String address) {
        final UserMail mail = new UserMail();
        mail.userId = userId;
        mail.address = address;
        return mail;
    }

    public UUID getUserId() { return this.userId; }
    public String getAddress() { return this.address; }
    public void setAddress(final String address) { this.address = address; }
}
