package de.cayu.cms.core.media.control;

import de.cayu.cms.core.common.ApiErrors;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks and prepares an upload. The type comes from the file's first bytes (magic bytes), never from its name.
 * Images are decoded and encoded again — this drops metadata (GPS, camera) and anything hidden in the file —
 * turned upright according to EXIF, and made available in a few widths for {@code srcset}. PDFs are stored as they
 * are (never opened). Videos (MP4/MOV, WebM) stay a file (too large for memory; MP4 metadata is removed by
 * {@link Mp4Metadata} after storing). Subtitles ({@code .vtt}) must be valid UTF-8 text. SVG and everything else is
 * rejected.
 */
public final class MediaProcessor {

    public static final long MAX_BYTES = 50L * 1024 * 1024;
    public static final long MAX_VIDEO_BYTES = 100L * 1024 * 1024;
    public static final long MAX_CAPTIONS_BYTES = 512L * 1024;
    /** MP4 brands of videos; image brands of the same container (HEIC, AVIF) are not among them. */
    private static final Set<String> VIDEO_BRANDS = Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42",
            "avc1", "M4V ", "M4VH", "M4VP", "mmp4", "dash", "qt  ");
    private static final int HEAD_BYTES = 64;
    /**
     * More pixels are refused before decoding ("pixel bomb"). Up to here large photos (phones: 50–200 megapixels)
     * are read coarser right away, so memory stays small (see decode).
     */
    public static final long MAX_PIXELS = 250_000_000L;
    public static final int[] WIDTHS = {480, 960, 1600};
    /** Longest side of a stored image: larger photos (phones: 4000 px and more) are made smaller on upload. */
    public static final int MAX_SIDE = 2560;
    /** WebP is made for every stored size up to this width — the website's {@code src} never uses a larger one. */
    public static final int WEBP_MAX_WIDTH = 1600;
    private static final float JPEG_QUALITY = 0.85f;
    /** Control characters except tab, line feed and carriage return. */
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");

    static {
        // TwelveMonkeys readers (WebP, better JPEG) register themselves as ImageIO plugins
        ImageIO.scanForPlugins();
        ImageIO.setUseCache(false);
    }

    enum Kind { JPEG, PNG, WEBP, PDF, MP4, WEBM, VTT }

    /** A prepared variant, e.g. 960 px wide. */
    public record Variant(int width, int height, byte[] bytes) {
    }

    /**
     * Result: {@code original} (re-encoded image, the PDF, the subtitles) or — for videos — {@code file} (the upload as
     * it is), its type and size, and smaller variants of images. {@code extension} matches the stored format
     * ({@code jpg}, {@code png}, {@code pdf}, {@code mp4}, {@code webm}, {@code vtt}). {@code webp}: the same image
     * as WebP for every size up to {@link #WEBP_MAX_WIDTH} (the original's has its width) — all of them or none.
     */
    public record Prepared(String mimeType, String extension, Integer width, Integer height, byte[] original,
                           List<Variant> variants, List<Variant> webp, Path file) {

        public Prepared(final String mimeType, final String extension, final Integer width, final Integer height,
                        final byte[] original, final List<Variant> variants) {
            this(mimeType, extension, width, height, original, variants, List.of(), null);
        }

        public long size() throws IOException {
            return this.file != null ? Files.size(this.file) : this.original.length;
        }
    }

    private MediaProcessor() {
    }

    /** An uploaded file: videos stay a file, everything else is checked in memory. */
    public static Prepared prepare(final Path upload) {
        try {
            final long size = Files.size(upload);
            final byte[] head = new byte[(int) Math.min(HEAD_BYTES, size)];
            try (InputStream in = Files.newInputStream(upload)) {
                in.readNBytes(head, 0, head.length);
            }
            final Kind kind = size == 0 ? null : detect(head);
            if (kind == Kind.MP4 || kind == Kind.WEBM) {
                if (size > MAX_VIDEO_BYTES) {
                    throw ApiErrors.badRequest("media.tooLarge");
                }
                return kind == Kind.MP4
                        ? new Prepared("video/mp4", "mp4", null, null, null, List.of(), List.of(), upload)
                        : new Prepared("video/webm", "webm", null, null, null, List.of(), List.of(), upload);
            }
            if (kind == Kind.VTT) {
                if (size > MAX_CAPTIONS_BYTES) {
                    throw ApiErrors.badRequest("media.tooLarge");
                }
                return captions(Files.readAllBytes(upload));
            }
            if (size > MAX_BYTES) {
                throw ApiErrors.badRequest("media.tooLarge");
            }
            return prepare(Files.readAllBytes(upload));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Subtitles: strict UTF-8, without byte order mark and without control characters other than line breaks/tabs. */
    static Prepared captions(final byte[] upload) {
        final String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(upload)).toString();
        } catch (final CharacterCodingException e) {
            throw ApiErrors.badRequest("media.unreadable");
        }
        final String clean = text.startsWith("\uFEFF") ? text.substring(1) : text;
        if (CONTROL.matcher(clean).find()) {
            throw ApiErrors.badRequest("media.unreadable");
        }
        return new Prepared("text/vtt", "vtt", null, null, clean.getBytes(StandardCharsets.UTF_8), List.of());
    }

    public static Prepared prepare(final byte[] upload) {
        if (upload.length == 0 || upload.length > MAX_BYTES) {
            throw ApiErrors.badRequest("media.tooLarge");
        }
        final Kind kind = detect(upload);
        if (kind == null || kind == Kind.MP4 || kind == Kind.WEBM) {
            throw ApiErrors.badRequest("media.unsupportedType");
        }
        if (kind == Kind.PDF) {
            return new Prepared("application/pdf", "pdf", null, null, upload, List.of());
        }
        if (kind == Kind.VTT) {
            if (upload.length > MAX_CAPTIONS_BYTES) {
                throw ApiErrors.badRequest("media.tooLarge");
            }
            return captions(upload);
        }
        try {
            final BufferedImage image = limited(upright(decode(upload), kind == Kind.JPEG ? exifOrientation(upload) : 1));
            final boolean alpha = image.getColorModel().hasAlpha();
            final String format = alpha ? "png" : "jpg";
            final List<Variant> variants = new ArrayList<>();
            final List<BufferedImage> forWebp = new ArrayList<>();
            for (final int width : WIDTHS) {
                if (width < image.getWidth()) {
                    final BufferedImage scaled = scale(image, width);
                    variants.add(new Variant(scaled.getWidth(), scaled.getHeight(), encode(scaled, alpha)));
                    forWebp.add(scaled);
                }
            }
            if (image.getWidth() <= WEBP_MAX_WIDTH) {
                forWebp.add(image);
            }
            return new Prepared(alpha ? "image/png" : "image/jpeg", format, image.getWidth(), image.getHeight(),
                    encode(image, alpha), variants, webp(forWebp, alpha), null);
        } catch (final IOException e) {
            throw ApiErrors.badRequest("media.unreadable");
        }
    }

    /** File type from the first bytes. */
    static Kind detect(final byte[] bytes) {
        if (startsWith(bytes, 0, 0xFF, 0xD8, 0xFF)) {
            return Kind.JPEG;
        }
        if (startsWith(bytes, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return Kind.PNG;
        }
        if (startsWith(bytes, 0, 'R', 'I', 'F', 'F') && startsWith(bytes, 8, 'W', 'E', 'B', 'P')) {
            return Kind.WEBP;
        }
        if (startsWith(bytes, 0, '%', 'P', 'D', 'F', '-')) {
            return Kind.PDF;
        }
        if (startsWith(bytes, 4, 'f', 't', 'y', 'p') && bytes.length >= 12
                && VIDEO_BRANDS.contains(new String(bytes, 8, 4, StandardCharsets.ISO_8859_1))) {
            return Kind.MP4;
        }
        if (startsWith(bytes, 0, 0x1A, 0x45, 0xDF, 0xA3)
                && new String(bytes, 0, Math.min(bytes.length, HEAD_BYTES), StandardCharsets.ISO_8859_1).contains("webm")) {
            return Kind.WEBM;
        }
        final int bom = startsWith(bytes, 0, 0xEF, 0xBB, 0xBF) ? 3 : 0;
        if (startsWith(bytes, bom, 'W', 'E', 'B', 'V', 'T', 'T')
                && (bytes.length == bom + 6 || " \t\r\n".indexOf(bytes[bom + 6]) >= 0)) {
            return Kind.VTT;
        }
        return null;
    }

    private static boolean startsWith(final byte[] bytes, final int offset, final int... expected) {
        if (bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((bytes[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static BufferedImage decode(final byte[] bytes) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("no reader");
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                final long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) {
                    throw ApiErrors.badRequest("media.tooManyPixels");
                }
                // a large photo is read with every n-th pixel: at most twice the stored size (so the scaling to it
                // stays smooth), never the full 50–200 megapixels in memory
                final int longest = Math.max(reader.getWidth(0), reader.getHeight(0));
                final int step = (longest + 2 * MAX_SIDE - 1) / (2 * MAX_SIDE);
                final ImageReadParam param = reader.getDefaultReadParam();
                if (step > 1) {
                    param.setSourceSubsampling(step, step, 0, 0);
                }
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * EXIF orientation (1–8) of a JPEG, 1 if there is none. Reads only APP1 "Exif" → IFD0 → tag 0x0112.
     */
    static int exifOrientation(final byte[] jpeg) {
        int pos = 2;
        while (pos + 4 < jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
            final int marker = jpeg[pos + 1] & 0xFF;
            final int length = ((jpeg[pos + 2] & 0xFF) << 8) | (jpeg[pos + 3] & 0xFF);
            if (marker == 0xE1 && startsWith(jpeg, pos + 4, 'E', 'x', 'i', 'f', 0, 0)) {
                return orientationFromTiff(jpeg, pos + 10, Math.min(jpeg.length, pos + 2 + length));
            }
            if (marker == 0xDA) {
                break;
            }
            pos += 2 + length;
        }
        return 1;
    }

    private static int orientationFromTiff(final byte[] b, final int tiff, final int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        final boolean little = b[tiff] == 'I';
        final int ifd = tiff + readInt(b, tiff + 4, little);
        if (ifd + 2 > end) {
            return 1;
        }
        final int entries = readShort(b, ifd, little);
        for (int i = 0; i < entries; i++) {
            final int entry = ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (readShort(b, entry, little) == 0x0112) {
                final int value = readShort(b, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int readShort(final byte[] b, final int at, final boolean little) {
        return little ? (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 : (b[at] & 0xFF) << 8 | (b[at + 1] & 0xFF);
    }

    private static int readInt(final byte[] b, final int at, final boolean little) {
        return little
                ? (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24
                : (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | (b[at + 3] & 0xFF);
    }

    /** Applies the EXIF orientation, so the stored image (without metadata) is the right way up. */
    static BufferedImage upright(final BufferedImage image, final int orientation) {
        if (orientation == 1) {
            return image;
        }
        final int w = image.getWidth();
        final int h = image.getHeight();
        final boolean swap = orientation >= 5;
        final AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.translate(0, h); t.scale(1, -1); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { }
        }
        final BufferedImage result = new BufferedImage(swap ? h : w, swap ? w : h, imageType(image));
        final Graphics2D g = result.createGraphics();
        g.drawImage(image, t, null);
        g.dispose();
        return result;
    }

    /** Smooth downscaling in halving steps (one big step looks jagged). */
    /** At most MAX_SIDE on the longest side — more no website needs, and the original is what larger screens get. */
    static BufferedImage limited(final BufferedImage image) {
        final int longest = Math.max(image.getWidth(), image.getHeight());
        if (longest <= MAX_SIDE) {
            return image;
        }
        return scale(image, Math.max(1, Math.round((float) image.getWidth() * MAX_SIDE / longest)));
    }

    static BufferedImage scale(final BufferedImage image, final int targetWidth) {
        final int targetHeight = Math.max(1, Math.round((float) image.getHeight() * targetWidth / image.getWidth()));
        BufferedImage current = image;
        int w = image.getWidth();
        int h = image.getHeight();
        do {
            w = Math.max(targetWidth, w / 2);
            h = w == targetWidth ? targetHeight : Math.max(targetHeight, h / 2);
            final BufferedImage next = new BufferedImage(w, h, imageType(image));
            final Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(current, 0, 0, w, h, null);
            g.dispose();
            current = next;
        } while (w != targetWidth);
        return current;
    }

    private static int imageType(final BufferedImage image) {
        return image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
    }

    private static byte[] encode(final BufferedImage image, final boolean alpha) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (alpha) {
                ImageIO.write(image, "png", out);
                return out.toByteArray();
            }
            final BufferedImage rgb = toRgb(image);
            final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream output = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(output);
                final ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** WebP of each image, or none at all if one of them fails (the website offers WebP per image, never half). */
    private static List<Variant> webp(final List<BufferedImage> images, final boolean alpha) {
        final List<Variant> webp = new ArrayList<>();
        for (final BufferedImage image : images) {
            final byte[] bytes = WebpEncoder.encode(image, alpha);
            if (bytes == null) {
                return List.of();
            }
            webp.add(new Variant(image.getWidth(), image.getHeight(), bytes));
        }
        return webp;
    }

    private static BufferedImage toRgb(final BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_INT_RGB) {
            return image;
        }
        final BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return rgb;
    }

    /** Safe base name for the website: "Mein Foto (1).HEIC" → "mein-foto-1". */
    public static String baseName(final String fileName) {
        final String name = fileName == null ? "" : fileName.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
        final String safe = name.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return safe.isEmpty() ? "datei" : safe.substring(0, Math.min(safe.length(), 80)).replaceAll("-+$", "");
    }

    static List<Integer> widths() {
        return Arrays.stream(WIDTHS).boxed().toList();
    }
}
