package de.cayu.cms.core.audit.entity;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Arrays;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * What kind of thing an entry of the log is about. {@code key} is how it is stored and sent ("Page", "SiteSetting") — the admin names it with
 * {@code audit.types.<key>}; AuditEntityTest checks that every kind has its name there.
 */
public enum AuditEntity {

    PAGE("Page"),
    PAGE_TEMPLATE("PageTemplate"),
    EVENT("Event"),
    EVENT_CATEGORY("EventCategory"),
    /** Somebody signed up for a date, signed off by the people running the website — the entry names the date, never the person. */
    REGISTRATION("Registration"),
    PINBOARD_NOTE("PinboardNote"),
    MEDIA("Media"),
    MENU("Menu"),
    FORM("Form"),
    FORM_TARGET("FormTarget"),
    SITE_SETTING("SiteSetting"),
    SITE_TEMPLATE("SiteTemplate"),
    ACCESSIBILITY_WORDS("AccessibilityWords"),
    USER("User"),
    PASSKEY("Passkey"),
    PASSWORD_LOGIN("PasswordLogin"),
    OIDC_LOGIN("OidcLogin"),
    RECOVERY("Recovery");

    private final String key;

    @JsonCreator
    AuditEntity(final String key) {
        this.key = key;
    }

    @JsonValue
    public String key() {
        return this.key;
    }

    /** The kind with this key, null for one this version does not know (an entry written by an older or newer CaYu). */
    public static AuditEntity of(final String key) {
        return Arrays.stream(values()).filter(kind -> kind.key.equals(key)).findFirst().orElse(null);
    }

    /** Stores the key, so the entries stay readable in the database and an enum constant can be renamed. */
    @Converter
    public static class Column implements AttributeConverter<AuditEntity, String> {

        @Override
        public String convertToDatabaseColumn(final AuditEntity kind) {
            return kind == null ? null : kind.key;
        }

        @Override
        public AuditEntity convertToEntityAttribute(final String key) {
            return AuditEntity.of(key);
        }
    }
}
