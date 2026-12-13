package de.cayu.cms.core.media.control;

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
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import jakarta.ws.rs.WebApplicationException;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;

/**
 * Checks and prepares an upload. The type comes from the file's first bytes (magic bytes), never from its name.
 * Images are decoded and encoded again — this drops metadata (GPS, camera) and anything hidden in the file —
 * turned upright according to EXIF, and made available in a few widths for {@code srcset}. PDFs are stored as they
 * are (never opened). Videos (MP4/MOV, WebM) stay a file (too large for memory; MP4 metadata is removed by
 * {@link Mp4Metadata} after storing). Subtitles ({@code .vtt}) must be valid UTF-8 text. SVG and everything else is
 * rejected.
 */
public final class MediaProcessor {

    /** The file is bigger than allowed for its kind; the file is no image, video or subtitles CaYu can read. */
    private static final String TOO_LARGE = "media.tooLarge";
    static final String UNREADABLE = "media.unreadable";
    private static final String UNSUPPORTED = "media.unsupportedType";
    /** Image format for pictures with see-through parts (ending and ImageIO name); the others become JPEG. */
    private static final String PNG = "png";
    /** Ending of a drawing's file. */
    private static final String SVG_ENDING = "svg";
    public static final long MAX_BYTES = 50L * 1024 * 1024;
    public static final long MAX_VIDEO_BYTES = 100L * 1024 * 1024;
    public static final long MAX_CAPTIONS_BYTES = 512L * 1024;
    /**
     * More pixels are refused before decoding ("pixel bomb"). Up to here large photos (phones: 50–200 megapixels)
     * are read coarser right away, so memory stays small (see decode).
     */
    public static final long MAX_PIXELS = 250_000_000L;
    /**
     * More pixels are refused for images that are always decoded whole, whatever the subsampling: WebP and progressive JPEG (the decoder
     * keeps every coefficient). 50 megapixels take about 200 MB as pixels — still every phone photo.
     */
    public static final long MAX_PIXELS_DECODED_WHOLE = 50_000_000L;
    /** Images decoded at the same time: each may take a few hundred MB, so many uploads at once cannot use up the memory. */
    private static final int PARALLEL_IMAGES = 2;
    private static final Semaphore IMAGES = new Semaphore(PARALLEL_IMAGES);
    public static final int[] WIDTHS = {480, 960, 1600};
    /** Longest side of a stored image: larger photos (phones: 4000 px and more) are made smaller on upload. */
    public static final int MAX_SIDE = 2560;
    /** WebP is made for every stored size up to this width — the website's {@code src} never uses a larger one. */
    public static final int WEBP_MAX_WIDTH = 1600;
    private static final float JPEG_QUALITY = 0.85f;
    private static final int BASE_NAME_LENGTH = 80;
    /**
     * Control characters in a text of a file (SVG, metadata): code 0 to 31 except tab (9), line feed (10) and carriage
     * return (13), and DEL (127). Unlike TextRules.CONTROL_CHARACTERS, a file may have Windows line ends.
     */
    private static final Pattern CONTROL = Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");

    static {
        // TwelveMonkeys readers (WebP, better JPEG) register themselves as ImageIO plugins
        ImageIO.scanForPlugins();
        ImageIO.setUseCache(false);
    }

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
        return prepare(upload, null);
    }

    /**
     * An uploaded file, for an SVG with the picture the admin's browser drew of it ({@code raster}, a PNG, may be null) — the server draws no SVG
     * itself. Other files ignore the picture.
     */
    public static Prepared prepare(final Path upload, final Path raster) {
        try {
            final long size = Files.size(upload);
            final byte[] head = new byte[(int) Math.min(FileKind.HEAD_BYTES, size)];
            try (InputStream in = Files.newInputStream(upload)) {
                in.readNBytes(head, 0, head.length);
            }
            final FileKind kind = size == 0 ? null : FileKind.of(head);
            return switch (kind) {
                case MP4 -> video(upload, size, FileKind.MP4, "mp4");
                case WEBM -> video(upload, size, FileKind.WEBM, "webm");
                case VTT -> {
                    if (size > MAX_CAPTIONS_BYTES) {
                        throw ApiErrors.badRequest(TOO_LARGE);
                    }
                    yield captions(Files.readAllBytes(upload));
                }
                // photos, PDF and unknown files: read into memory and checked there — prepare(byte[]) says no to what is not taken
                case JPEG, PNG, WEBP, GIF, PDF -> inMemory(upload, size);
                case SVG -> {
                    if (size > SvgCleaner.MAX_BYTES || raster != null && Files.size(raster) > MAX_BYTES) {
                        throw ApiErrors.badRequest(SvgCleaner.TOO_LARGE);
                    }
                    yield svg(Files.readAllBytes(upload), raster == null ? null : Files.readAllBytes(raster));
                }
                case null -> inMemory(upload, size);
            };
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Prepared inMemory(final Path upload, final long size) throws IOException {
        if (size > MAX_BYTES) {
            throw ApiErrors.badRequest(TOO_LARGE);
        }
        return prepare(Files.readAllBytes(upload));
    }

    /** A video stays the uploaded file — too large for memory, and nothing in it is changed. */
    private static Prepared video(final Path upload, final long size, final FileKind kind, final String extension) {
        if (size > MAX_VIDEO_BYTES) {
            throw ApiErrors.badRequest(TOO_LARGE);
        }
        return new Prepared(kind.mimeType(), extension, null, null, null, List.of(), List.of(), upload);
    }

    /** Subtitles: strict UTF-8, without byte order mark and without control characters other than line breaks/tabs. */
    static Prepared captions(final byte[] upload) {
        final String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(upload)).toString();
        } catch (final CharacterCodingException _) {
            throw ApiErrors.badRequest(UNREADABLE);
        }
        final String clean = text.startsWith("\uFEFF") ? text.substring(1) : text;
        if (CONTROL.matcher(clean).find()) {
            throw ApiErrors.badRequest(UNREADABLE);
        }
        return new Prepared(FileKind.VTT.mimeType(), "vtt", null, null, clean.getBytes(StandardCharsets.UTF_8), List.of());
    }

    public static Prepared prepare(final byte[] upload) {
        if (upload.length == 0 || upload.length > MAX_BYTES) {
            throw ApiErrors.badRequest(TOO_LARGE);
        }
        final FileKind kind = FileKind.of(upload);
        return switch (kind) {
            case JPEG, PNG, WEBP -> image(upload, kind);
            case PDF -> new Prepared(FileKind.PDF.mimeType(), "pdf", null, null, upload, List.of());
            case VTT -> {
                if (upload.length > MAX_CAPTIONS_BYTES) {
                    throw ApiErrors.badRequest(TOO_LARGE);
                }
                yield captions(upload);
            }
            // an SVG without a picture of it (import, template): shown as itself, the icons of the website then come from its name
            case SVG -> svg(upload, null);
            // GIF is known, but not taken; videos only come as a file (prepare(Path)), never as bytes in memory
            case GIF, MP4, WEBM -> throw ApiErrors.badRequest(UNSUPPORTED);
            case null -> throw ApiErrors.badRequest(UNSUPPORTED);
        };
    }

    /**
     * A drawing: cleaned first (so a refused file says why), then the browser's picture of it checked like any photo and kept as the drawing's
     * version of its width — for the icons of the website. Size of the medium: the drawing's own.
     */
    static Prepared svg(final byte[] upload, final byte[] raster) {
        final SvgCleaner.Cleaned cleaned = SvgCleaner.clean(upload);
        if (raster == null) {
            return new Prepared(FileKind.SVG.mimeType(), SVG_ENDING, cleaned.width(), cleaned.height(), cleaned.svg(), List.of());
        }
        if (FileKind.of(raster) != FileKind.PNG) {
            throw ApiErrors.badRequest(SvgCleaner.RASTER_NOT_PNG);
        }
        final Prepared picture = image(raster, FileKind.PNG);
        final Variant version = new Variant(picture.width(), picture.height(), picture.original());
        return new Prepared(FileKind.SVG.mimeType(), SVG_ENDING, cleaned.width(), cleaned.height(), cleaned.svg(), List.of(version));
    }

    /** A photo: turned upright, made smaller if needed, in every width as JPEG/PNG and WebP — at most {@value #PARALLEL_IMAGES} at a time. */
    private static Prepared image(final byte[] upload, final FileKind kind) {
        IMAGES.acquireUninterruptibly();
        try {
            return prepareImage(upload, kind);
        } finally {
            IMAGES.release();
        }
    }

    private static Prepared prepareImage(final byte[] upload, final FileKind kind) {
        try {
            final long maxPixels = decodedWhole(upload, kind) ? MAX_PIXELS_DECODED_WHOLE : MAX_PIXELS;
            final BufferedImage image = limited(upright(decode(upload, maxPixels), kind == FileKind.JPEG ? exifOrientation(upload) : 1));
            final boolean alpha = image.getColorModel().hasAlpha();
            final String format = alpha ? PNG : "jpg";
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
            return new Prepared(alpha ? FileKind.PNG.mimeType() : FileKind.JPEG.mimeType(), format, image.getWidth(), image.getHeight(),
                    encode(image, alpha), variants, webp(forWebp, alpha), null);
        } catch (final IOException _) {
            throw ApiErrors.badRequest(UNREADABLE);
        } catch (final WebApplicationException refused) {
            // our own answer (too many pixels): as it is
            throw refused;
        } catch (final RuntimeException broken) {
            // a reader that trips over a damaged file: unreadable, not a fault of the server
            Log.debugf("image unreadable: %s", broken.toString());
            throw ApiErrors.badRequest(UNREADABLE);
        }
    }

    /** WebP and progressive JPEG are decoded whole: reading every n-th pixel does not save memory there. */
    private static boolean decodedWhole(final byte[] upload, final FileKind kind) {
        return switch (kind) {
            case WEBP -> true;
            case JPEG -> progressive(upload);
            case PNG, GIF, PDF, VTT, MP4, WEBM, SVG -> false;
        };
    }

    private static BufferedImage decode(final byte[] bytes, final long maxPixels) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("no reader");
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                final long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > maxPixels) {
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

    /** JPEG markers (after an FF): APP1 holds the EXIF data, "start of scan" begins the picture itself — no EXIF after it. */
    private static final int APP1 = 0xE1;
    private static final int START_OF_SCAN = 0xDA;
    /** The start of the EXIF data in APP1: "Exif" and two zero bytes. */
    private static final int[] EXIF = {'E', 'x', 'i', 'f', 0, 0};

    /** JPEG "start of frame" markers of progressive pictures (Huffman SOF2, SOF6; arithmetic SOF10, SOF14, ITU T.81 Table B.1). */
    private static final Set<Integer> PROGRESSIVE_FRAMES = Set.of(0xC2, 0xC6, 0xCA, 0xCE);

    /** Whether a JPEG is progressive: its frame marker, before the first scan. */
    static boolean progressive(final byte[] jpeg) {
        int position = 2;
        while (position + 4 < jpeg.length && (jpeg[position] & 0xFF) == 0xFF) {
            final int marker = jpeg[position + 1] & 0xFF;
            if (PROGRESSIVE_FRAMES.contains(marker)) {
                return true;
            }
            if (marker == START_OF_SCAN) {
                break;
            }
            final int length = ((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF);
            position += 2 + length;
        }
        return false;
    }

    /** EXIF orientation (1–8) of a JPEG, 1 if there is none. Reads only APP1 "Exif" → IFD0 → tag 0x0112. */
    static int exifOrientation(final byte[] jpeg) {
        int position = 2;
        while (position + 4 < jpeg.length && (jpeg[position] & 0xFF) == 0xFF) {
            final int marker = jpeg[position + 1] & 0xFF;
            final int length = ((jpeg[position + 2] & 0xFF) << 8) | (jpeg[position + 3] & 0xFF);
            if (marker == APP1 && FileKind.startsWith(jpeg, position + 4, EXIF)) {
                return orientationFromTiff(jpeg, position + 10, Math.min(jpeg.length, position + 2 + length));
            }
            if (marker == START_OF_SCAN) {
                break;
            }
            position += 2 + length;
        }
        return 1;
    }

    private static int orientationFromTiff(final byte[] bytes, final int tiff, final int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        final boolean littleEndian = bytes[tiff] == 'I';
        final int ifd = tiff + readInt(bytes, tiff + 4, littleEndian);
        // an offset with the top bit set turns negative: before the TIFF data, so none
        if (ifd < tiff || ifd + 2 > end) {
            return 1;
        }
        final int entries = readShort(bytes, ifd, littleEndian);
        for (int index = 0; index < entries; index++) {
            final int entry = ifd + 2 + index * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (readShort(bytes, entry, littleEndian) == 0x0112) {
                final int value = readShort(bytes, entry + 8, littleEndian);
                // 1 to 8 are the EXIF orientations; anything else: as it is
                if (value >= 1 && value <= 8) {
                    return value;
                }
                return 1;
            }
        }
        return 1;
    }

    private static int readShort(final byte[] bytes, final int at, final boolean littleEndian) {
        return littleEndian ? (bytes[at] & 0xFF) | (bytes[at + 1] & 0xFF) << 8 : (bytes[at] & 0xFF) << 8 | (bytes[at + 1] & 0xFF);
    }

    private static int readInt(final byte[] bytes, final int at, final boolean littleEndian) {
        return littleEndian
                ? (bytes[at] & 0xFF) | (bytes[at + 1] & 0xFF) << 8 | (bytes[at + 2] & 0xFF) << 16 | (bytes[at + 3] & 0xFF) << 24
                : (bytes[at] & 0xFF) << 24 | (bytes[at + 1] & 0xFF) << 16 | (bytes[at + 2] & 0xFF) << 8 | (bytes[at + 3] & 0xFF);
    }

    /** Applies the EXIF orientation, so the stored image (without metadata) is the right way up. */
    static BufferedImage upright(final BufferedImage image, final int orientation) {
        if (orientation == 1) {
            return image;
        }
        final int width = image.getWidth();
        final int height = image.getHeight();
        final boolean swap = orientation >= 5;
        final AffineTransform transform = new AffineTransform();
        switch (orientation) {
            case 2 -> { transform.translate(width, 0); transform.scale(-1, 1); }
            case 3 -> { transform.translate(width, height); transform.rotate(Math.PI); }
            case 4 -> { transform.translate(0, height); transform.scale(1, -1); }
            case 5 -> { transform.rotate(-Math.PI / 2); transform.scale(-1, 1); }
            case 6 -> { transform.translate(height, 0); transform.rotate(Math.PI / 2); }
            case 7 -> { transform.scale(-1, 1); transform.translate(-height, 0); transform.translate(0, width); transform.rotate(3 * Math.PI / 2); }
            case 8 -> { transform.translate(0, width); transform.rotate(3 * Math.PI / 2); }
            default -> { }
        }
        final int newWidth = swap ? height : width;
        final int newHeight = swap ? width : height;
        final BufferedImage result = new BufferedImage(newWidth, newHeight, imageType(image));
        final Graphics2D graphics = result.createGraphics();
        graphics.drawImage(image, transform, null);
        graphics.dispose();
        return result;
    }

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
        int width = image.getWidth();
        int height = image.getHeight();
        do {
            width = Math.max(targetWidth, width / 2);
            height = width == targetWidth ? targetHeight : Math.max(targetHeight, height / 2);
            final BufferedImage next = new BufferedImage(width, height, imageType(image));
            final Graphics2D graphics = next.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(current, 0, 0, width, height, null);
            graphics.dispose();
            current = next;
        } while (width != targetWidth);
        return current;
    }

    private static int imageType(final BufferedImage image) {
        return image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
    }

    static byte[] encode(final BufferedImage image, final boolean alpha) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (alpha) {
                ImageIO.write(image, PNG, out);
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
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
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
        final Graphics2D graphics = rgb.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.drawImage(image, 0, 0, null);
        graphics.dispose();
        return rgb;
    }

    /** Safe base name for the website: "Mein Foto (1).HEIC" → "mein-foto-1", "!!!.jpg" → "datei". */
    public static String baseName(final String fileName) {
        final String name = fileName == null ? "" : withoutEnding(fileName);
        final String safe = TextRules.slug(name, BASE_NAME_LENGTH);
        return safe.isEmpty() ? "datei" : safe;
    }

    private static boolean isAsciiLetterOrDigit(final int character) {
        return character < 128 && Character.isLetterOrDigit(character);
    }

    /** Without the ending after the last ".", if it is one (1 to 5 letters or digits): "a.b.jpg" → "a.b", "Version 2.0" → "Version 2". */
    private static String withoutEnding(final String fileName) {
        final int dot = fileName.lastIndexOf('.');
        final String ending = dot < 0 ? "" : fileName.substring(dot + 1);
        final boolean isEnding = !ending.isEmpty() && ending.length() <= 5 && ending.chars().allMatch(MediaProcessor::isAsciiLetterOrDigit);
        return isEnding ? fileName.substring(0, dot) : fileName;
    }
}
