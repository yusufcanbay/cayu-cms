package de.cayu.cms.core.sitetemplate.control;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The photos of a website template, in one place: how their files are named and which image types they may be —
 * the same for the built-in templates, own templates and their ZIP files.
 */
public final class TemplatePhotos {

    /**
     * The file name of a photo: 1 to 60 small letters, digits or "-", then a picture ending.
     * "hero-sprechstunde.jpg" ✓, "Hero.JPG" ✗ (capitals), "../a.png" ✗ (a path), "hero.gif" ✗ (not a template type).
     */
    private static final Pattern FILE_NAME = Pattern.compile("^[a-z0-9-]{1,60}\\.(jpg|jpeg|png|webp)$");

    /** The image types a template takes, with the ending its files get. */
    private static final Map<String, String> ENDINGS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private TemplatePhotos() {
    }

    /** A file name a template photo may have (see FILE_NAME). */
    public static boolean isFileName(final String file) {
        return file != null && FILE_NAME.matcher(file).matches();
    }

    /** The image type of a photo file: "a.png" → image/png, "a.webp" → image/webp, otherwise image/jpeg. */
    public static String mimeType(final String file) {
        if (file.endsWith(".png")) {
            return "image/png";
        }
        if (file.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    /** The ending for an image type ("image/png" → "png"); empty for types a template does not take (SVG, PDF …). */
    public static Optional<String> ending(final String mimeType) {
        return Optional.ofNullable(ENDINGS.get(mimeType));
    }
}
