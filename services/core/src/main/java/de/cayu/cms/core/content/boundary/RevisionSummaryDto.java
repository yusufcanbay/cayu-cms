package de.cayu.cms.core.content.boundary;

import de.cayu.cms.core.content.entity.RevisionReason;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Revision for the history list; {@code titles} per language view.
 */
public record RevisionSummaryDto(
        UUID id,
        RevisionReason reason,
        Map<String, String> titles,
        UUID userId,
        Instant dateCreated
) {
}
