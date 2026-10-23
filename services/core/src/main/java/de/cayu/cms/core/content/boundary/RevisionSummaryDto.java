package de.cayu.cms.core.content.boundary;

import de.cayu.cms.core.content.entity.RevisionReason;

import java.time.Instant;
import java.util.UUID;

public record RevisionSummaryDto(
        UUID id,
        RevisionReason reason,
        String title,
        UUID userId,
        Instant dateCreated
) {
}
