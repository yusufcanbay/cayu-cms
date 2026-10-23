package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

import java.time.Instant;
import java.util.UUID;

/**
 * Full page with its draft, for the editor.
 */
public record PageDto(
        UUID id,
        PageType type,
        String slug,
        String language,
        String title,
        String description,
        PageStatus status,
        boolean unpublishedChanges,
        JsonNode content,
        Instant publishedAt,
        Instant dateModified,
        Long version
) {
}
