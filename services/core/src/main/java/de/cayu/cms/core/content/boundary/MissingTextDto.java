package de.cayu.cms.core.content.boundary;

/**
 * Required value still empty in a view — the editor highlights it.
 */
public record MissingTextDto(String blockId, String field) {
}
