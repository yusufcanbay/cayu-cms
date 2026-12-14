package de.cayu.cms.core.content.boundary;

import tools.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

import de.cayu.cms.core.content.entity.RevisionReason;

public record RevisionDto(
        UUID id,
        RevisionReason reason,
        JsonNode translations,
        JsonNode content,
        UUID userId,
        Instant dateCreated,
        Instant dateModified
) {
}
