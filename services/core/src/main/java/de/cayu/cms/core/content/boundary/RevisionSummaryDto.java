package de.cayu.cms.core.content.boundary;

import de.cayu.cms.core.content.entity.RevisionReason;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Revision for the history list; {@code titles} per language view, {@code userName} null if the person was removed
 * or the change came from the admin token. {@code dateModified} = time of the state held.
 */
public record RevisionSummaryDto(
        UUID id,
        RevisionReason reason,
        Map<String, String> titles,
        UUID userId,
        String userName,
        Instant dateCreated,
        Instant dateModified
) {
}
