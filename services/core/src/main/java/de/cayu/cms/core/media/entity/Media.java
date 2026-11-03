package de.cayu.cms.core.media.entity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import de.cayu.cms.core.entity.UuidEntity;

/**
 * An uploaded image or PDF. The file itself lives on disk; {@code variants} lists the generated sizes.
 */
@Entity
@Table(name = "media")
public class Media extends UuidEntity {

    /**
     * Names in {@code variants}: {@code {"sizes": [{"width": 480, "height": 320}, ...], "webp": true}} — written by
     * MediaService, read through {@link #variantWidths()} and {@link #hasWebp()}.
     */
    public static final String SIZES = "sizes";
    public static final String WIDTH = "width";
    public static final String HEIGHT = "height";
    public static final String WEBP = "webp";

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "mime_type", length = 100, nullable = false)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    private Integer width;

    private Integer height;

    /** Alternative text per language view, e.g. {@code {"de": "...", "en": "..."}}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "alt_texts", columnDefinition = "jsonb")
    private JsonNode altTexts;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private JsonNode variants;

    public String getFileName() { return this.fileName; }
    public void setFileName(final String fileName) { this.fileName = fileName; }
    public String getMimeType() { return this.mimeType; }
    public void setMimeType(final String mimeType) { this.mimeType = mimeType; }
    public long getSizeBytes() { return this.sizeBytes; }
    public void setSizeBytes(final long sizeBytes) { this.sizeBytes = sizeBytes; }
    public Integer getWidth() { return this.width; }
    public void setWidth(final Integer width) { this.width = width; }
    public Integer getHeight() { return this.height; }
    public void setHeight(final Integer height) { this.height = height; }
    public JsonNode getAltTexts() { return this.altTexts; }
    public void setAltTexts(final JsonNode altTexts) { this.altTexts = altTexts; }
    public JsonNode getVariants() { return this.variants; }
    public void setVariants(final JsonNode variants) { this.variants = variants; }

    /** The widths of the smaller versions, smallest first as made; empty without any. */
    public List<Integer> variantWidths() {
        final List<Integer> widths = new ArrayList<>();
        if (this.variants != null) {
            this.variants.path(SIZES).forEach(size -> widths.add(size.path(WIDTH).asInt()));
        }
        return widths;
    }

    /** There is a WebP of every size up to MediaProcessor.WEBP_MAX_WIDTH. */
    public boolean hasWebp() {
        return this.variants != null && this.variants.path(WEBP).asBoolean(false);
    }
}
