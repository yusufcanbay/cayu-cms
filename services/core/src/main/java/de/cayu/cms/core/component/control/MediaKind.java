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
    CAPTIONS("text/vtt"),
    /** A map picture — an image, but made in the editor from an address instead of chosen. */
    MAP("image/");

    /** Drawings (SVG): an image type, but only taken as the logo (ticket #43) — no crop, sizes or AI check for them in the blocks. */
    public static final String SVG_TYPE = "image/svg+xml";

    private final String mimePrefix;

    MediaKind(final String mimePrefix) {
        this.mimePrefix = mimePrefix;
    }

    /** Rendered as a picture ({@code src, srcset, width, height, alt}). */
    public boolean isImage() {
        return switch (this) {
            case IMAGE, MAP -> true;
            case VIDEO, CAPTIONS -> false;
        };
    }

    public boolean matches(final String mimeType) {
        if (mimeType == null || !mimeType.startsWith(this.mimePrefix)) {
            return false;
        }
        return switch (this) {
            case IMAGE, MAP -> !SVG_TYPE.equals(mimeType);
            case VIDEO, CAPTIONS -> true;
        };
    }

    /** What may be the logo of the website: a picture or a drawing. */
    public static boolean fitsAsLogo(final String mimeType) {
        return IMAGE.matches(mimeType) || SVG_TYPE.equals(mimeType);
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
