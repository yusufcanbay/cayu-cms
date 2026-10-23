package de.cayu.cms.core.content.boundary;

import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;

import java.time.Instant;
import java.util.UUID;

/**
 * Page without content, for the page list.
 */
public record PageSummaryDto(
        UUID id,
        PageType type,
        String slug,
        String language,
        String title,
        PageStatus status,
        boolean unpublishedChanges,
        Instant publishedAt,
        Instant dateModified
) {
}
