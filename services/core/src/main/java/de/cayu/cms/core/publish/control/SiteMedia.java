package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.media.control.ImageCrops;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.media.control.ImageCrops.Crop;
import de.cayu.cms.core.publish.control.SiteModel.MediaFile;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;

/**
 * Images, videos and subtitles on the website: their addresses and sizes for the templates ({@code src}, {@code srcset}, WebP), the section
 * of an image chosen in the editor, and the stored files the website needs.
 */
@ApplicationScoped
public class SiteMedia {

    private static final String MEDIA_FILES = "media/";
    private static final String WEBP_ENDING = ".webp";
    /** Characters not safe in a file name of a download: all but letters, digits, ".", "_", "-" (each becomes "-"). */
    private static final Pattern UNSAFE_FILE_CHARS = Pattern.compile("[^A-Za-z0-9._-]");
    /** Widest version used for {@code src} (pixels) — larger screens pick a larger one from {@code srcset}. */
    private static final int SRC_MAX_WIDTH = 1600;
    /** A section not moved yet: the middle of the image (percent across and down). */
    private static final int CENTER = 50;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    ImageCrops imageCrops;

    /** A medium: an image with its sizes and alt text, a video or subtitles as their file; unknown or of the wrong kind removed. */
    void resolveMediaFile(final Map<String, FieldSchema> fields, final ObjectNode data, final String name, final FieldSchema field,
                                  final JsonNode value, final String view, final Map<String, MediaFile> media, final Set<String> usedMedia,
                                  final Mode mode) {
        // translatable media (subtitles per language): the medium of this view
        final String mediaId = field.translatable() ? SiteViews.textIn(value, view) : value.asText();
        final MediaKind kind = field.mediaKind();
        final MediaFile file = media.get(mediaId);
        if (file == null || !kind.matches(file.mimeType())) {
            Log.warnf("medium %s not found or not of kind %s, left out", mediaId, kind);
            data.putNull(name);
            return;
        }
        if (!kind.isImage()) {
            usedMedia.add(file.id());
            // video or subtitles: just the file
            data.putObject(name)
                    .put(TemplateData.SRC, this.mediaUrl(mode, file, null))
                    .put(TemplateData.TYPE, file.mimeType());
            return;
        }
        // a decorative image gets alt="" — screen readers skip it
        String alt = data.path(ComponentValidator.DECORATIVE).asBoolean(false) ? "" : SiteViews.textIn(data.get(ComponentValidator.ALT), view);
        if (alt.isEmpty() && !data.path(ComponentValidator.DECORATIVE).asBoolean(false)) {
            alt = SiteViews.textIn(file.altTexts(), view);
        }
        final ObjectNode resolved = data.putObject(name);
        // the whole image: the editor draws a new section from it while it is dragged (unused on the website)
        resolved.put(TemplateData.FULL, this.mediaUrl(mode, file, this.srcWidth(file)));
        if (this.resolveCrop(fields, data, name, file, resolved, usedMedia, mode)) {
            resolved.put(TemplateData.ALT, alt);
            return;
        }
        usedMedia.add(file.id());
        resolved.put(TemplateData.SRC, this.mediaUrl(mode, file, this.srcWidth(file)));
        resolved.put(TemplateData.SRCSET, this.srcset(mode, file));
        resolved.put(TemplateData.WEBP, mode.webp() ? this.webpSrcset(mode, file) : null);
        resolved.put(TemplateData.ALT, alt);
        if (file.width() != null && file.height() != null) {
            resolved.put(TemplateData.WIDTH, file.width());
            resolved.put(TemplateData.HEIGHT, file.height());
        } else {
            resolved.putNull(TemplateData.WIDTH);
            resolved.putNull(TemplateData.HEIGHT);
        }
    }
    /**
     * An image with a section chosen in the editor ({@code <name>CropX}, {@code <name>CropY}, {@code <name>CropZoom}
     * beside it, e.g. a face in the round photo of the team): the image becomes that square, made from the original.
     * False if there is none (or it cannot be made) — then the whole image is shown.
     */
    private boolean resolveCrop(final Map<String, FieldSchema> fields, final ObjectNode data, final String name,
                                final MediaFile file, final ObjectNode resolved, final Set<String> usedMedia,
                                final Mode mode) {
        if (!fields.containsKey(name + Crop.FIELD_ZOOM) || file.width() == null || file.height() == null) {
            return false;
        }
        final JsonNode cropX = data.get(name + Crop.FIELD_X);
        final JsonNode cropY = data.get(name + Crop.FIELD_Y);
        final JsonNode zoom = data.get(name + Crop.FIELD_ZOOM);
        if (cropX == null && cropY == null && zoom == null) {
            return false;
        }
        // not moved yet: the middle of the image
        final int x = cropX == null ? CENTER : cropX.asInt();
        final int y = cropY == null ? CENTER : cropY.asInt();
        final int scale = zoom == null ? Crop.MIN_ZOOM : zoom.asInt();
        final Crop crop = Crop.of(x, y, scale);
        if (crop == null) {
            return false;
        }
        final ImageCrops.Made made = this.imageCrops.ensure(UUID.fromString(file.id()), crop);
        if (made == null) {
            return false;
        }
        usedMedia.add(file.id() + crop.suffix());
        final int side = ImageCrops.side(file.width(), file.height(), crop);
        final String src = mode.mediaBase() + file.id() + "/" + this.cropFileName(file, crop, false);
        resolved.put(TemplateData.SRC, src);
        resolved.put(TemplateData.SRCSET, src + " " + side + "w");
        String webp = null;
        if (mode.webp() && made.webp() != null) {
            webp = mode.mediaBase() + file.id() + "/" + this.cropFileName(file, crop, true) + " " + side + "w";
        }
        resolved.put(TemplateData.WEBP, webp);
        resolved.put(TemplateData.WIDTH, side);
        resolved.put(TemplateData.HEIGHT, side);
        return true;
    }
    /** {@code <name>-crop-40-25-150.jpg} or {@code .webp} */
    private String cropFileName(final MediaFile file, final Crop crop, final boolean webp) {
        final String safe = this.safeFileName(file.fileName());
        final int dot = safe.lastIndexOf('.');
        final String base = dot < 0 ? safe : safe.substring(0, dot);
        final String ending;
        if (webp) {
            ending = WEBP_ENDING;
        } else if (dot < 0) {
            ending = "";
        } else {
            ending = safe.substring(dot);
        }
        return base + crop.suffix() + ending;
    }
    /** A section of a used medium and its WebP (made when the page was rendered). */
    void addCrop(final MediaFile file, final Crop crop, final Map<String, Path> media) {
        final ImageCrops.Made made = this.imageCrops.ensure(UUID.fromString(file.id()), crop);
        if (made == null) {
            Log.warnf("section %s of medium %s missing, not copied", crop.suffix(), file.id());
            return;
        }
        media.put(MEDIA_FILES + file.id() + "/" + this.cropFileName(file, crop, false), made.file());
        if (made.webp() != null) {
            media.put(MEDIA_FILES + file.id() + "/" + this.cropFileName(file, crop, true), made.webp());
        }
    }
    /** Width used for {@code src}: the largest version up to 1600 px (null = the original). */
    Integer srcWidth(final MediaFile file) {
        if (file.width() != null && file.width() <= SRC_MAX_WIDTH) {
            return null;
        }
        return file.variantWidths().stream().filter(width -> width <= SRC_MAX_WIDTH).max(Integer::compare).orElse(null);
    }
    /** All versions with their widths — the browser picks the one that fits. */
    private String srcset(final Mode mode, final MediaFile file) {
        final List<String> entries = new ArrayList<>();
        file.variantWidths().stream().sorted().forEach(width -> entries.add(this.mediaUrl(mode, file, width) + " " + width + "w"));
        if (file.width() != null) {
            entries.add(this.mediaUrl(mode, file, null) + " " + file.width() + "w");
        }
        return String.join(", ", entries);
    }
    /** The WebP versions (every size up to 1600 px) with their widths; null if the medium has none. */
    private String webpSrcset(final Mode mode, final MediaFile file) {
        if (!file.webp()) {
            return null;
        }
        return String.join(", ", this.webpWidths(file).stream()
                .map(width -> mode.mediaBase() + file.id() + "/" + this.webpFileName(file, width) + " "
                        + (width == null ? file.width() : width) + "w")
                .toList());
    }
    /** Sizes that have a WebP: the smaller versions up to 1600 px, and the original (null) if it is not larger. */
    private List<Integer> webpWidths(final MediaFile file) {
        final List<Integer> widths = new ArrayList<>(file.variantWidths().stream()
                .filter(width -> width <= MediaProcessor.WEBP_MAX_WIDTH).sorted().toList());
        if (file.width() != null && file.width() <= MediaProcessor.WEBP_MAX_WIDTH) {
            widths.add(null);
        }
        return widths;
    }
    /** {@code <name>.webp} or {@code <name>-960.webp} */
    private String webpFileName(final MediaFile file, final Integer width) {
        final String safe = this.safeFileName(file.fileName());
        final int dot = safe.lastIndexOf('.');
        final String base = dot < 0 ? safe : safe.substring(0, dot);
        final String size = width == null ? "" : "-" + width;
        return base + size + WEBP_ENDING;
    }
    /** {@code /media/<id>/<name>.jpg} or {@code /media/<id>/<name>-960.jpg} */
    String mediaUrl(final Mode mode, final MediaFile file, final Integer width) {
        return mode.mediaBase() + file.id() + "/" + this.fileName(file, width);
    }
    private String fileName(final MediaFile file, final Integer width) {
        final String safe = this.safeFileName(file.fileName());
        if (width == null) {
            return safe;
        }
        final int dot = safe.lastIndexOf('.');
        return dot < 0 ? safe + "-" + width : safe.substring(0, dot) + "-" + width + safe.substring(dot);
    }
    /**
     * The icons of the website ({@link SiteIcons}): from the logo, else from the name — also when the logo's file is missing or unreadable, so the
     * website is still published. The version of the header is enough and quicker to read than the original.
     */
    Map<String, byte[]> icons(final MediaFile logo, final String siteName, final String designCss) {
        if (logo == null) {
            return SiteIcons.fromName(siteName, designCss);
        }
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        final Map<String, byte[]> icons = new LinkedHashMap<>();
        if (logo.isSvg()) {
            // the cleaned drawing is the icon of every browser that reads SVG; ICO and PNG from the picture the admin's browser drew of it
            final byte[] drawing = this.read(dir.resolve(logo.id()), logo);
            if (drawing != null) {
                icons.put(SiteIcons.SVG, drawing);
            }
        }
        final String source = this.iconSource(logo);
        final BufferedImage picture = source == null ? null : this.picture(dir.resolve(source), logo);
        if (picture != null) {
            icons.putAll(SiteIcons.fromLogo(picture));
            return icons;
        }
        Log.warnf("logo %s has no picture to read, tab icons from the name", logo.id());
        final Map<String, byte[]> fromName = SiteIcons.fromName(siteName, designCss);
        // a drawing stays the SVG icon — only ICO and PNG from the name
        fromName.putAll(icons);
        return fromName;
    }

    /**
     * The file the icons are drawn from: a picture's header version (enough, and quicker than the original), a drawing's PNG version — null for a
     * drawing without one (imported, or from a template).
     */
    private String iconSource(final MediaFile logo) {
        if (logo.isSvg()) {
            return logo.variantWidths().isEmpty() ? null : logo.id() + "-" + logo.variantWidths().getFirst();
        }
        return logo.variantWidths().contains(SiteLayout.LOGO_WIDTH) ? logo.id() + "-" + SiteLayout.LOGO_WIDTH : logo.id();
    }

    private BufferedImage picture(final Path source, final MediaFile logo) {
        if (!Files.isRegularFile(source)) {
            return null;
        }
        try {
            return ImageIO.read(source.toFile());
        } catch (final IOException exception) {
            Log.warnf("logo %s not readable (%s)", logo.id(), exception.getClass().getSimpleName());
            return null;
        }
    }

    private byte[] read(final Path source, final MediaFile logo) {
        try {
            return Files.readAllBytes(source);
        } catch (final IOException exception) {
            Log.warnf("drawing of logo %s not readable (%s)", logo.id(), exception.getClass().getSimpleName());
            return null;
        }
    }

    /** Original and all versions of a used medium (their stored files — the writer links or copies them). */
    void addMedia(final MediaFile file, final Map<String, Path> media) {
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        // a drawing only as itself: its version is the browser's PNG, kept for the icons, not for the website
        final List<Integer> widths = file.isSvg() ? new ArrayList<>() : new ArrayList<>(file.variantWidths());
        widths.add(null);
        for (final Integer width : widths) {
            final Path source = dir.resolve(width == null ? file.id() : file.id() + "-" + width);
            if (Files.isRegularFile(source)) {
                media.put(MEDIA_FILES + file.id() + "/" + this.fileName(file, width), source);
            } else {
                Log.warnf("file of medium %s missing (%s), not copied", file.id(), source);
            }
        }
        if (file.webp()) {
            for (final Integer width : this.webpWidths(file)) {
                final Path source = dir.resolve(MediaStorage.webpName(file.id(), width));
                if (Files.isRegularFile(source)) {
                    media.put(MEDIA_FILES + file.id() + "/" + this.webpFileName(file, width), source);
                } else {
                    Log.warnf("WebP of medium %s missing (%s), not copied", file.id(), source);
                }
            }
        }
    }
    private String safeFileName(final String fileName) {
        final String safe = UNSAFE_FILE_CHARS.matcher(fileName).replaceAll("-");
        return safe.startsWith(".") ? "file" + safe : safe;
    }
}
