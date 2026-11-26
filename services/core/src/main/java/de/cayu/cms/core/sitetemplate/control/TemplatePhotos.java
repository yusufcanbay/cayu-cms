package de.cayu.cms.core.sitetemplate.control;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The photos of a website template, in one place: how their files are named and which image types they may be —
 * the same for the built-in templates, own templates and their ZIP files. Built-in templates may bring videos and their subtitles too
 * ({@link #isMediaFileName}); own templates and ZIP files stay with photos.
 */
public final class TemplatePhotos {

    /**
     * The file name of a photo: 1 to 60 small letters, digits or "-", then a picture ending.
     * "hero-sprechstunde.jpg" ✓, "Hero.JPG" ✗ (capitals), "../a.png" ✗ (a path), "hero.gif" ✗ (not a template type).
     */
    private static final Pattern FILE_NAME = Pattern.compile("^[a-z0-9-]{1,60}\\.(jpg|jpeg|png|webp)$");

    /**
     * The file name of a video or its subtitles in a built-in template: like a photo's, ending in .webm, .mp4 or .vtt.
     * "rundgang.webm" ✓, "rundgang-de.vtt" ✓, "rundgang.de.vtt" ✗ (one dot only), "film.avi" ✗.
     */
    private static final Pattern VIDEO_FILE_NAME = Pattern.compile("^[a-z0-9-]{1,60}\\.(webm|mp4|vtt)$");

    /** The image types a template takes, with the ending its files get. */
    private static final Map<String, String> ENDINGS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private TemplatePhotos() {
    }

    /** A file name a template photo may have (see FILE_NAME). */
    public static boolean isFileName(final String file) {
        return file != null && FILE_NAME.matcher(file).matches();
    }

    /** A file a built-in template may bring: a photo, a video or subtitles. */
    public static boolean isMediaFileName(final String file) {
        return isFileName(file) || file != null && VIDEO_FILE_NAME.matcher(file).matches();
    }

    /** A video or subtitles — kept as a file, not read as a picture. */
    public static boolean isVideoOrCaptions(final String file) {
        return file != null && VIDEO_FILE_NAME.matcher(file).matches();
    }

    /** The type of a video or subtitles file: "a.webm" → video/webm, "a.mp4" → video/mp4, "a.vtt" → text/vtt. */
    public static String videoMimeType(final String file) {
        if (file.endsWith(".vtt")) {
            return "text/vtt";
        }
        return file.endsWith(".mp4") ? "video/mp4" : "video/webm";
    }

    /** The type of any file of a template: a video or subtitles by {@link #videoMimeType}, else a photo by {@link #mimeType}. */
    public static String typeOf(final String file) {
        return isVideoOrCaptions(file) ? videoMimeType(file) : mimeType(file);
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
