package de.cayu.cms.core.footer.boundary;

import tools.jackson.databind.JsonNode;

/**
 * The footer being edited (ticket #45): {@code footer} its blocks and legal pages ({@code {"blocks": [...], "legal": {"imprint", "privacy"}}}),
 * {@code changed} whether it differs from the footer online — it goes online when an admin publishes.
 */
public record FooterDto(JsonNode footer, Boolean changed) {
}
