package de.cayu.cms.core.media.control;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

/**
 * Square sections of images, chosen in the editor (e.g. a face for the round photos of the team): made from the stored
 * original, which stays as it is. Stored beside it as {@code <id>-crop-<x>-<y>-<zoom>} (same format as the original)
 * and {@code <id>-crop-<x>-<y>-<zoom>.webp}, made once and kept (at most {@link #MAX_PER_MEDIUM} per medium) — deleting the medium deletes them too. Blocking I/O
 * and image work — call from a worker thread.
 */
@ApplicationScoped
public class ImageCrops {

    /** Side of a section in pixels: twice the 12rem the team shows, sharp on high-resolution screens. */
    public static final int SIDE = 480;
    /**
     * Sections kept per medium: the oldest unused beyond go (each preview of a moved section makes one; without a bound that would fill the
     * disk). A website online keeps its own copies (SiteRenderer.addCrop), a section gone here is made again when needed.
     */
    static final int MAX_PER_MEDIUM = 30;

    /**
     * The name of a section of an image: "-crop-", x and y of the focus in percent (groups 1, 2: up to 3 digits), the
     * zoom (group 3: 3 digits), then optionally the ending (group 4). "foto-crop-50-30-150.webp" ✓, "foto-480.webp" ✗.
     */
    private static final Pattern NAME = Pattern.compile("^.+-crop-(\\d{1,3})-(\\d{1,3})-(\\d{3})(\\.[a-z]{3,4})?$");

    private static final String CROP_INFIX = "-crop-";
    private static final String WEBP_ENDING = ".webp";
    private static final String TEMPORARY_ENDING = ".tmp";

    @Inject
    MediaConfig mediaConfig;

    /**
     * Where the section lies: {@code positionX}/{@code positionY} 0–100 = which part of the overflowing image shows
     * (50 = the middle, like {@code object-position}), {@code zoom} 100–400 = how much larger than the smallest section
     * that fills the square.
     */
    public record Crop(int positionX, int positionY, int zoom) {

        /** Endings of the three fields beside an image whose section can be chosen ({@code imageCropX}) — shared with the admin (contracts/editor.json). */
        public static final String FIELD_X = "CropX";
        public static final String FIELD_Y = "CropY";
        public static final String FIELD_ZOOM = "CropZoom";
        public static final int MIN_ZOOM = 100;
        public static final int MAX_ZOOM = 400;

        /** Null if a value is out of range — then the image is shown as it is. */
        public static Crop of(final int positionX, final int positionY, final int zoom) {
            if (positionX < 0 || positionX > 100 || positionY < 0 || positionY > 100 || zoom < MIN_ZOOM || zoom > MAX_ZOOM) {
                return null;
            }
            return new Crop(positionX, positionY, zoom);
        }

        /** The section from the end of a name ({@code foto-crop-40-25-150.jpg}, also without extension), or null. */
        public static Crop ofName(final String name) {
            final Matcher matcher = NAME.matcher(name);
            if (!matcher.matches()) {
                return null;
            }
            // the parts of a NAME
            // the focus in percent, x then y: 40, 25
            final int focusX = 1;
            final int focusY = 2;
            // the zoom: 150
            final int zoomed = 3;
            final int positionX = Integer.parseInt(matcher.group(focusX));
            final int positionY = Integer.parseInt(matcher.group(focusY));
            final int zoom = Integer.parseInt(matcher.group(zoomed));
            return of(positionX, positionY, zoom);
        }

        /** {@code -crop-40-25-150}: the part of the file names. */
        public String suffix() {
            return CROP_INFIX + this.positionX + "-" + this.positionY + "-" + this.zoom;
        }
    }

    /** The made section and its WebP (null if there is none). */
    public record Made(Path file, Path webp) {
    }

    /** Side in pixels of the section of an image of this size (it is square). */
    public static int side(final int width, final int height, final Crop crop) {
        return Math.min(SIDE, squareOf(width, height, crop));
    }

    /** The section of a medium, made now if it is not there yet; null if the original cannot be read. */
    public Made ensure(final UUID mediaId, final Crop crop) {
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        final Path file = dir.resolve(mediaId + crop.suffix());
        final Path webp = dir.resolve(mediaId + crop.suffix() + WEBP_ENDING);
        try {
            if (Files.isRegularFile(file)) {
                // used again: newest, so it is not the one that goes when there are too many
                Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
                return new Made(file, Files.isRegularFile(webp) ? webp : null);
            }
            final Path original = dir.resolve(mediaId.toString());
            final BufferedImage image = Files.isRegularFile(original) ? ImageIO.read(original.toFile()) : null;
            if (image == null) {
                Log.warnf("original of medium %s not readable, no section", mediaId);
                return null;
            }
            final BufferedImage section = section(image, crop);
            final boolean alpha = image.getColorModel().hasAlpha();
            // written beside it first: a page rendered at the same time never reads half a file
            this.writeAtomically(file, MediaProcessor.encode(section, alpha));
            final byte[] webpBytes = WebpEncoder.encode(section, alpha);
            if (webpBytes != null) {
                this.writeAtomically(webp, webpBytes);
            }
            Log.infof("section %s of medium %s made", crop.suffix(), mediaId);
            this.keepNewest(dir, mediaId);
            return new Made(file, webpBytes != null ? webp : null);
        } catch (final IOException exception) {
            Log.warnf(exception, "section %s of medium %s not made", crop.suffix(), mediaId);
            return null;
        }
    }

    /** The square of the image the crop describes, at most {@link #SIDE} pixels. */
    static BufferedImage section(final BufferedImage image, final Crop crop) {
        final int width = image.getWidth();
        final int height = image.getHeight();
        final int side = squareOf(width, height, crop);
        final int left = Math.round((width - side) * crop.positionX() / 100f);
        final int top = Math.round((height - side) * crop.positionY() / 100f);
        final BufferedImage square = image.getSubimage(left, top, side, side);
        return side > SIDE ? MediaProcessor.scale(square, SIDE) : copy(square);
    }

    /** A sub-image shares the pixels of the whole one — the encoders want an image of its own. */
    private static BufferedImage copy(final BufferedImage image) {
        final BufferedImage own = new BufferedImage(image.getWidth(), image.getHeight(),
                image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        own.createGraphics().drawImage(image, 0, 0, null);
        return own;
    }

    /** Side of the square in the original: the shorter side, smaller by the zoom. */
    private static int squareOf(final int width, final int height, final Crop crop) {
        return Math.max(1, Math.round(Math.min(width, height) * 100f / crop.zoom()));
    }

    /** At most {@link #MAX_PER_MEDIUM} sections of a medium: the ones used longest ago go, with their WebP. */
    private void keepNewest(final Path dir, final UUID mediaId) throws IOException {
        final String prefix = mediaId + CROP_INFIX;
        final List<Path> sections;
        try (Stream<Path> files = Files.list(dir)) {
            sections = files.filter(path -> {
                final String name = path.getFileName().toString();
                return name.startsWith(prefix) && !name.endsWith(WEBP_ENDING) && !name.endsWith(TEMPORARY_ENDING);
            }).sorted(Comparator.comparing(ImageCrops::lastModified).reversed()).toList();
        }
        for (final Path old : sections.subList(Math.min(MAX_PER_MEDIUM, sections.size()), sections.size())) {
            Files.deleteIfExists(old);
            Files.deleteIfExists(old.resolveSibling(old.getFileName() + WEBP_ENDING));
            Log.debugf("section %s of medium %s removed (too many)", old.getFileName(), mediaId);
        }
    }

    private static FileTime lastModified(final Path path) {
        try {
            return Files.getLastModifiedTime(path);
        } catch (final IOException _) {
            // gone meanwhile (another request removed it): counts as oldest
            return FileTime.fromMillis(0);
        }
    }

    private void writeAtomically(final Path target, final byte[] bytes) throws IOException {
        final Path temporary = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + TEMPORARY_ENDING);
        Files.write(temporary, bytes);
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
