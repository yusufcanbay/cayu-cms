package de.cayu.cms.core.footer.boundary;

import tools.jackson.databind.JsonNode;

/**
 * The footer exactly as stored (ticket #45): {@code draft} the one being edited, {@code published} the one online — each null while none was saved,
 * the website then shows the footer made from its footer menu; {@code social} the social media links online (null when put back: they stay). Read and
 * put back around changes of the whole website (E2E tests).
 */
public record FooterStoredDto(JsonNode draft, JsonNode published, JsonNode social) {
}
