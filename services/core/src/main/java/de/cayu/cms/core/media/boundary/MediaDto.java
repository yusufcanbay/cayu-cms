package de.cayu.cms.core.media.boundary;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A medium for the admin. {@code variants} = widths of the smaller versions; {@code altTexts} per language view.
 */
public record MediaDto(
        UUID id,
        String fileName,
        String mimeType,
        long sizeBytes,
        Integer width,
        Integer height,
        List<Integer> variants,
        Map<String, String> altTexts,
        Instant dateCreated
) {
}
