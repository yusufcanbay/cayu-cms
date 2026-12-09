package de.cayu.cms.core.event.boundary;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.event.entity.EventStatus;

/**
 * A date of the calendar. Texts per language view; {@code endDate} only over several days, {@code endTime} only with {@code startTime},
 * {@code repeat} only for dates of one day, {@code registration} only for dates one can sign up for (ticket #31) — null where there is none.
 * Place and note may be missing or empty in a view.
 */
public record EventDto(
        UUID id,
        @NotNull LocalDate startDate,
        LocalDate endDate,
        LocalTime startTime,
        LocalTime endTime,
        @Valid RepeatDto repeat,
        @Valid RegistrationDto registration,
        @NotEmpty @Size(max = EventDto.MAX_VIEWS) Map<@Pattern(regexp = Languages.KEY_PATTERN) String,
                @NotBlank @Size(max = EventDto.MAX_TITLE) @Pattern(regexp = TextRules.ONE_LINE) String> titles,
        @Size(max = EventDto.MAX_VIEWS) Map<@Pattern(regexp = Languages.KEY_PATTERN) String,
                @NotNull @Size(max = EventDto.MAX_PLACE) @Pattern(regexp = TextRules.ONE_LINE) String> places,
        @Size(max = EventDto.MAX_VIEWS) Map<@Pattern(regexp = Languages.KEY_PATTERN) String,
                @NotNull @Size(max = EventDto.MAX_NOTE) String> notes,
        @NotNull @Size(max = EventDto.MAX_CATEGORIES) Set<@NotNull UUID> categories,
        @NotNull EventStatus status
) {

    /** More language views than a website can switch on (7 languages, 2 with easy language) — a limit against huge requests. */
    public static final int MAX_VIEWS = 20;
    /** Lengths of the columns (V9__events.sql). */
    public static final int MAX_TITLE = 200;
    public static final int MAX_PLACE = 200;
    public static final int MAX_NOTE = 500;
    /** More categories for one date make no sense — a limit against huge requests. */
    public static final int MAX_CATEGORIES = 50;
}
