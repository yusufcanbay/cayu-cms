package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Full page with its draft, for the editor.
 */
public record PageDto(
        UUID id,
        PageType type,
        PageStatus status,
        boolean unpublishedChanges,
        Map<String, TranslationDto> translations,
        JsonNode content,
        Instant publishedAt,
        Instant dateModified,
        Long version
) {
}
