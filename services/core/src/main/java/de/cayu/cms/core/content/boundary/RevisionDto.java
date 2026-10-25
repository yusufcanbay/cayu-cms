package de.cayu.cms.core.content.boundary;

import com.fasterxml.jackson.databind.JsonNode;
import de.cayu.cms.core.content.entity.RevisionReason;

import java.time.Instant;
import java.util.UUID;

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
