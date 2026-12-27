package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Value types of component fields.
 */
public enum FieldKind {
    /** Single line of plain text. */
    TEXT,
    /** Plain text with line breaks. */
    MULTILINE,
    /** Limited HTML (paragraphs, bold, italic, links, lists) — sanitized on save and before rendering. */
    RICHTEXT,
    NUMBER,
    BOOLEAN,
    /** One of {@code choices}. */
    CHOICE,
    /** http(s), mailto, tel or a site-relative path. */
    URL,
    EMAIL,
    PHONE,
    /** A bank account ({@link de.cayu.cms.core.common.Iban}), stored without spaces. */
    IBAN,
    /** {@code HH:MM}. */
    TIME,
    /** {@code YYYY-MM-DD}. */
    DATE,
    /** Id of an uploaded medium. */
    MEDIA,
    /** Id of a form. */
    FORM,
    /** Id of one of the targets of the block's form (where its answers go) — only admins choose it. */
    TARGET,
    /** Name of one of the website icons ({@link SiteIcons}). */
    ICON,
    /** Repeated group of {@code fields}, e.g. cards, opening hours, team members. */
    LIST,
    /** Posts chosen by hand, in their order: ids of pages of the type POST (latest posts). */
    POSTS,
    /** Id of one of the website's addresses (setting "addresses") — none: its main address. */
    ADDRESS,
    /** Categories of dates chosen (ticket #32): ids of event categories — none: all dates. */
    CATEGORIES;

    @JsonCreator
    public static FieldKind of(final String value) {
        return FieldKind.valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String json() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
