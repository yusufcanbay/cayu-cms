package de.cayu.cms.core.accessibility.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/**
 * An area that is not accessible, as the accessibility statement names it: what, what is done about it, by when, and
 * how to get the information otherwise. Empty measure, schedule or alternative stay to be filled in on the page.
 */
public record BarrierDto(
        @NotBlank @Size(max = 120) @Pattern(regexp = TextRules.ONE_LINE) String title,
        @Size(max = 1000) String description,
        @Size(max = 500) String measure,
        @Size(max = 200) String schedule,
        @Size(max = 500) String alternative
) {
}
