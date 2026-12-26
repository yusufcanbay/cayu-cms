package de.cayu.cms.core.publish.control;

import java.time.DayOfWeek;
import java.util.Optional;

/** The days of the block opening-hours (choices in components/opening-hours.json) as days of the week. */
final class WeekDays {

    private WeekDays() {
    }

    /** {@code mon} → Monday; empty for anything else — the component allows no other day, only one stored by hand can be. */
    static Optional<DayOfWeek> of(final String day) {
        return switch (day) {
            case "mon" -> Optional.of(DayOfWeek.MONDAY);
            case "tue" -> Optional.of(DayOfWeek.TUESDAY);
            case "wed" -> Optional.of(DayOfWeek.WEDNESDAY);
            case "thu" -> Optional.of(DayOfWeek.THURSDAY);
            case "fri" -> Optional.of(DayOfWeek.FRIDAY);
            case "sat" -> Optional.of(DayOfWeek.SATURDAY);
            case "sun" -> Optional.of(DayOfWeek.SUNDAY);
            default -> Optional.empty();
        };
    }
}
