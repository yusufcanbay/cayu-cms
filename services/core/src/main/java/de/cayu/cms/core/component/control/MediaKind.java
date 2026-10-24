package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * What a {@link FieldKind#MEDIA} field accepts ({@code "accept"} in the schema, default {@link #IMAGE}).
 */
public enum MediaKind {
    IMAGE("image/"),
    VIDEO("video/"),
    /** Subtitles ({@code text/vtt}). */
    CAPTIONS("text/vtt");

    private final String mimePrefix;

    MediaKind(final String mimePrefix) {
        this.mimePrefix = mimePrefix;
    }

    public boolean matches(final String mimeType) {
        return mimeType != null && mimeType.startsWith(this.mimePrefix);
    }

    @JsonCreator
    public static MediaKind of(final String value) {
        return MediaKind.valueOf(value.toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String json() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
