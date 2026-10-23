package de.cayu.cms.core.component.control;

/**
 * A required value that is still empty in a language view, e.g. block {@code b3}, field {@code cards[1].title}.
 */
public record MissingText(String blockId, String field) {
}
