package de.cayu.cms.core.accessibility.boundary;

import de.cayu.cms.core.accessibility.control.WordKind;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** "Do not tell me about this word on this website any more" — straight from a hint. */
public record IgnoredWordDto(@NotNull WordKind kind, @NotNull @Size(min = 1, max = WordListDto.MAX_LENGTH) String word) {
}
