package de.cayu.cms.core.form.boundary;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/** A form; {@code targets} = its further targets (id and name) that pages can choose at their form block. */
public record FormDto(UUID id, String name, String recipientEmail, JsonNode definition, Long version, List<Target> targets) {

    public record Target(UUID id, String name) {
    }
}
