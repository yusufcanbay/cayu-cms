package de.cayu.cms.core.accessibility.boundary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * The words of the checks for one language: link texts that say nothing ("hier"), image descriptions that describe
 * nothing ("Bild").
 */
public record LanguageWordsDto(String language, @NotNull @Valid WordListDto vagueLinks, @NotNull @Valid WordListDto emptyAlts) {
}
