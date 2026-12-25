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
        @NotBlank @Size(max = BarrierDto.MAX_TITLE) @Pattern(regexp = TextRules.ONE_LINE) String title,
        @Size(max = BarrierDto.MAX_DESCRIPTION) String description,
        @Size(max = BarrierDto.MAX_MEASURE) String measure,
        @Size(max = BarrierDto.MAX_SCHEDULE) String schedule,
        @Size(max = BarrierDto.MAX_ALTERNATIVE) String alternative
) {

    /** Longest name of the area (characters) — a heading in the statement. */
    public static final int MAX_TITLE = 120;

    /** Longest text on what is not accessible (characters). */
    public static final int MAX_DESCRIPTION = 1000;

    /** Longest text on what is done about it (characters). */
    public static final int MAX_MEASURE = 500;

    /** Longest text on by when (characters). */
    public static final int MAX_SCHEDULE = 200;

    /** Longest text on how to get the information otherwise (characters). */
    public static final int MAX_ALTERNATIVE = 500;
}
