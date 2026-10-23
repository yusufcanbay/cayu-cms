package de.cayu.cms.core.form.boundary;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.UUID;

public record FormDto(UUID id, String name, String recipientEmail, JsonNode definition, Long version) {
}
