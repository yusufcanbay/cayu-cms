package de.cayu.cms.core.publish.control;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The days of a month as the weeks of a table (ticket #32): each week from the first day of the week of the country (Monday in Germany, Sunday in the
 * US) to the last, days of the month before and after left empty; on each day the dates that take place on it — a date over several days on each of
 * them. The entries are those of an events block (CalendarEvents: {@code date}, {@code until}, {@code from}, {@code title}).
 */
final class MonthGrid {

    /** Most months of dates ahead, this one counted: two years — a school year and the next one; later dates are still in the list. */
    static final int MAX_MONTHS = 24;
    private static final int DAYS_A_WEEK = 7;

    /** One day of a week: {@code inMonth} false for the days of the month before or after, which stay empty. */
    record Day(LocalDate date, boolean inMonth, List<Map<String, Object>> events) {
    }

    /** One row of the table: its number in the year (as the country counts weeks) and its seven days. */
    record Week(int number, List<Day> days) {
    }

    private MonthGrid() {
    }

    /**
     * The months to show from {@code first} on: up to the month of the last day of any date, at least {@code first} itself, at most
     * {@link #MAX_MONTHS}.
     */
    static List<YearMonth> months(final YearMonth first, final List<Map<String, Object>> entries) {
        YearMonth last = first;
        for (final Map<String, Object> entry : entries) {
            final YearMonth ends = YearMonth.from(lastDay(entry));
            if (ends.isAfter(last)) {
                last = ends;
            }
        }
        final YearMonth limit = first.plusMonths(MAX_MONTHS - 1);
        if (last.isAfter(limit)) {
            last = limit;
        }
        final List<YearMonth> months = new ArrayList<>();
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            months.add(month);
        }
        return months;
    }

    /** The weeks of {@code month}, each beginning on the first day of the week of {@code weeks}, with the dates of each day of the month. */
    static List<Week> weeks(final YearMonth month, final WeekFields weeks, final List<Map<String, Object>> entries) {
        final DayOfWeek firstDay = weeks.getFirstDayOfWeek();
        final LocalDate end = month.atEndOfMonth();
        final List<Week> rows = new ArrayList<>();
        for (LocalDate start = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDay)); !start.isAfter(end); start = start.plusWeeks(1)) {
            final List<Day> days = new ArrayList<>();
            for (int offset = 0; offset < DAYS_A_WEEK; offset++) {
                final LocalDate day = start.plusDays(offset);
                final boolean inMonth = YearMonth.from(day).equals(month);
                List<Map<String, Object>> on = List.of();
                if (inMonth) {
                    on = on(day, entries);
                }
                days.add(new Day(day, inMonth, on));
            }
            // the number of the row's week: its first day may lie in the month before, but it is the same week as the 1st
            rows.add(new Week(start.get(weeks.weekOfWeekBasedYear()), days));
        }
        return rows;
    }

    /** The dates on {@code day}: from their first to their last day; those with a time after those without, then by time and title. */
    static List<Map<String, Object>> on(final LocalDate day, final List<Map<String, Object>> entries) {
        return entries.stream()
                .filter(entry -> !day.isBefore(firstDay(entry)) && !day.isAfter(lastDay(entry)))
                .sorted(Comparator.comparing((Map<String, Object> entry) -> text(entry, CalendarEvents.FROM))
                        .thenComparing(entry -> text(entry, CalendarEvents.TITLE)))
                .toList();
    }

    private static LocalDate firstDay(final Map<String, Object> entry) {
        return LocalDate.parse(String.valueOf(entry.get(CalendarEvents.DATE)));
    }

    /** The last day of a date: its {@code until}, a date of one day ends on its first. */
    private static LocalDate lastDay(final Map<String, Object> entry) {
        final Object until = entry.get(CalendarEvents.UNTIL);
        if (until == null) {
            return firstDay(entry);
        }
        return LocalDate.parse(String.valueOf(until));
    }

    /** A text of an entry, "" when it has none — "" sorts first: a date without a time before those with one. */
    private static String text(final Map<String, Object> entry, final String key) {
        final Object value = entry.get(key);
        if (value == null) {
            return "";
        }
        return String.valueOf(value);
    }
}
