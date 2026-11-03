package de.cayu.cms.core.content.boundary;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

/**
 * Page without content, for the page list; {@code views} as in {@link PageDto}.
 */
public record PageSummaryDto(
        UUID id,
        PageType type,
        PageStatus status,
        boolean unpublishedChanges,
        Map<String, TranslationDto> translations,
        Map<String, ViewStateDto> views,
        Instant publishedAt,
        Instant dateModified
) {
}
