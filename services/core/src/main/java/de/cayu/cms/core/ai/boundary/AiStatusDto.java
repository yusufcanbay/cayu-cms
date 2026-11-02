package de.cayu.cms.core.ai.boundary;

/** What editors need to know: whether the AI check is on, who gets the page, and whether photos go along. */
public record AiStatusDto(boolean enabled, String provider, String model, boolean images) {
}
