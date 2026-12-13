package de.cayu.cms.core.media.control;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

/**
 * The kind of a file by its first bytes (its "signature") — never by its name, which anyone can choose. Used when a file is uploaded and when photos go to the AI check.
 * Which kinds an upload may be decides MediaProcessor (GIF is known, but not taken).
 */
public enum FileKind {

    JPEG("image/jpeg"),
    PNG("image/png"),
    WEBP("image/webp"),
    GIF("image/gif"),
    PDF("application/pdf"),
    MP4("video/mp4"),
    WEBM("video/webm"),
    VTT("text/vtt"),
    /** Only a candidate by its start — SvgCleaner decides whether it really is a drawing. */
    SVG("image/svg+xml");

    /** JPEG: FF D8 ("start of image"), then FF (the next marker). */
    private static final int[] JPEG_START = {0xFF, 0xD8, 0xFF};
    /** PNG: 89, "PNG", CR LF, 1A, LF — the 89 and the line ends show a file broken on the way as text. */
    private static final int[] PNG_START = {0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    /** WebP: "RIFF" (the container), 4 bytes of length, then "WEBP" at byte 8. */
    private static final int[] RIFF = {'R', 'I', 'F', 'F'};
    private static final int[] WEBP_MARK = {'W', 'E', 'B', 'P'};
    private static final int WEBP_AT = 8;
    /** GIF: "GIF87a" or "GIF89a" — the two versions. */
    private static final int[] GIF87 = {'G', 'I', 'F', '8', '7', 'a'};
    private static final int[] GIF89 = {'G', 'I', 'F', '8', '9', 'a'};
    /** PDF: "%PDF-", then the version. */
    private static final int[] PDF_START = {'%', 'P', 'D', 'F', '-'};
    /** MP4: 4 bytes of box length, "ftyp" at byte 4, then the brand (4 letters) at byte 8. */
    private static final int[] FTYP = {'f', 't', 'y', 'p'};
    private static final int FTYP_AT = 4;
    private static final int BRAND_AT = 8;
    private static final int BRAND_LENGTH = 4;
    /** MP4 brands of videos; image brands of the same container (HEIC, AVIF) are not among them. */
    private static final Set<String> VIDEO_BRANDS = Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "M4V ", "M4VH", "M4VP", "mmp4", "dash", "qt  ");
    /** WebM: 1A 45 DF A3 (an EBML file, like Matroska), with "webm" as its kind in the first bytes. */
    private static final int[] EBML = {0x1A, 0x45, 0xDF, 0xA3};
    private static final String WEBM_KIND = "webm";
    /** WebVTT subtitles: "WEBVTT", then the end of the line, a space or a tab — maybe after the byte order mark EF BB BF of UTF-8. */
    private static final int[] BYTE_ORDER_MARK = {0xEF, 0xBB, 0xBF};
    private static final int[] WEBVTT = {'W', 'E', 'B', 'V', 'T', 'T'};
    private static final String AFTER_WEBVTT = " \t\r\n";
    /** SVG: after a byte order mark and blanks, the element itself, an XML declaration or a comment before it. */
    private static final List<String> SVG_STARTS = List.of("<svg", "<?xml", "<!--");
    /** How many first bytes are enough to tell every kind. */
    public static final int HEAD_BYTES = 64;

    private final String mimeType;

    FileKind(final String mimeType) {
        this.mimeType = mimeType;
    }

    public String mimeType() {
        return this.mimeType;
    }

    /** The kind of the file that starts with these bytes ({@link #HEAD_BYTES} are enough), null if it is none of them. */
    public static FileKind of(final byte[] bytes) {
        if (startsWith(bytes, 0, JPEG_START)) {
            return JPEG;
        }
        if (startsWith(bytes, 0, PNG_START)) {
            return PNG;
        }
        if (startsWith(bytes, 0, RIFF) && startsWith(bytes, WEBP_AT, WEBP_MARK)) {
            return WEBP;
        }
        if (startsWith(bytes, 0, GIF87) || startsWith(bytes, 0, GIF89)) {
            return GIF;
        }
        if (startsWith(bytes, 0, PDF_START)) {
            return PDF;
        }
        if (startsWith(bytes, FTYP_AT, FTYP) && bytes.length >= BRAND_AT + BRAND_LENGTH
                && VIDEO_BRANDS.contains(new String(bytes, BRAND_AT, BRAND_LENGTH, StandardCharsets.ISO_8859_1))) {
            return MP4;
        }
        if (startsWith(bytes, 0, EBML) && new String(bytes, 0, Math.min(bytes.length, HEAD_BYTES), StandardCharsets.ISO_8859_1).contains(WEBM_KIND)) {
            return WEBM;
        }
        final int start = startsWith(bytes, 0, BYTE_ORDER_MARK) ? BYTE_ORDER_MARK.length : 0;
        final int end = start + WEBVTT.length;
        if (startsWith(bytes, start, WEBVTT) && (bytes.length == end || AFTER_WEBVTT.indexOf(bytes[end]) >= 0)) {
            return VTT;
        }
        final String text = new String(bytes, start, Math.min(bytes.length, HEAD_BYTES) - start, StandardCharsets.UTF_8).stripLeading();
        if (SVG_STARTS.stream().anyMatch(text::startsWith)) {
            return SVG;
        }
        return null;
    }

    /** The bytes from {@code offset} on are {@code expected} (each 0–255). */
    static boolean startsWith(final byte[] bytes, final int offset, final int... expected) {
        if (bytes.length < offset + expected.length) {
            return false;
        }
        for (int index = 0; index < expected.length; index++) {
            if ((bytes[offset + index] & 0xFF) != expected[index]) {
                return false;
            }
        }
        return true;
    }
}
