package de.cayu.cms.core.event.boundary;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;

/** A category of dates with its name per language view; {@code events} = how many dates are in it (only in answers). */
public record EventCategoryDto(
        UUID id,
        @NotEmpty @Size(max = Languages.MAX_VIEWS) Map<@Pattern(regexp = Languages.KEY_PATTERN) String,
                @NotBlank @Size(max = EventCategoryDto.MAX_NAME) @Pattern(regexp = TextRules.ONE_LINE) String> names,
        Long events
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public EventCategoryDto {
        events = events != null ? events : 0L;
    }


    /** Length of the column (V9__events.sql). */
    public static final int MAX_NAME = 100;
}
