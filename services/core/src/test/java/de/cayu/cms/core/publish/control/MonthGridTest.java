package de.cayu.cms.core.publish.control;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.WeekFields;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The table of a month: where the weeks begin, which days stay empty, on which days a date stands, how many months there are. */
class MonthGridTest {

    /** December 2026 begins on a Tuesday and ends on a Thursday: empty days before and after in both ways of counting weeks. */
    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);
    /** Weeks as Germany counts them (Monday first, ISO 8601 numbers) and as the US does (Sunday first). */
    private static final WeekFields GERMANY = WeekFields.of(Locale.GERMANY);
    private static final WeekFields US = WeekFields.of(Locale.US);
    /** December 2026 spans five rows either way: 1st in the first, 31st in the fifth. */
    private static final int ROWS = 5;
    private static final int DAYS_A_WEEK = 7;
    /** Monday 30 November 2026 lies in ISO week 49, as does Tuesday 1 December. */
    private static final int FIRST_WEEK = 49;

    @Test
    void theWeekBeginsOnTheFirstDayOfTheCountry() {
        final List<MonthGrid.Week> german = MonthGrid.weeks(DECEMBER, GERMANY, List.of());
        assertThat(german).hasSize(ROWS);
        assertThat(german).allSatisfy(week -> assertThat(week.days()).hasSize(DAYS_A_WEEK));
        assertThat(german.getFirst().days().getFirst().date()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(german.getFirst().days().getFirst().date().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(german.getFirst().number()).isEqualTo(FIRST_WEEK);
        final List<MonthGrid.Week> american = MonthGrid.weeks(DECEMBER, US, List.of());
        assertThat(american.getFirst().days().getFirst().date().getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
    }

    @Test
    void daysOfTheMonthsBeforeAndAfterStayEmpty() {
        final List<MonthGrid.Week> weeks = MonthGrid.weeks(DECEMBER, GERMANY, List.of(entry("2026-11-30", null, null, "November"),
                entry("2027-01-01", null, null, "Neujahr")));
        // Monday 30 November: shown, not of this month, no date on it — the last day before the 1st
        final MonthGrid.Day before = weeks.getFirst().days().getFirst();
        assertThat(before.inMonth()).isFalse();
        assertThat(before.events()).isEmpty();
        assertThat(weeks.getFirst().days().get(1).inMonth()).isTrue();
        // Thursday 31 December is of the month, Friday 1 January not
        final List<MonthGrid.Day> last = weeks.getLast().days();
        assertThat(last.get(3).date()).isEqualTo(DECEMBER.atEndOfMonth());
        assertThat(last.get(3).inMonth()).isTrue();
        assertThat(last.get(4).inMonth()).isFalse();
        assertThat(last.get(4).events()).isEmpty();
    }

    @Test
    void aDateStandsOnEachOfItsDaysAndNotOneMore() {
        // Sports week from 30 December into January: on the 30th and 31st, not on the 29th
        final Map<String, Object> week = entry("2026-12-30", "2027-01-02", null, "Sportwoche");
        final List<Map<String, Object>> entries = List.of(week);
        assertThat(MonthGrid.on(LocalDate.of(2026, 12, 29), entries)).isEmpty();
        assertThat(MonthGrid.on(LocalDate.of(2026, 12, 30), entries)).containsExactly(week);
        assertThat(MonthGrid.on(LocalDate.of(2027, 1, 2), entries)).containsExactly(week);
        assertThat(MonthGrid.on(LocalDate.of(2027, 1, 3), entries)).isEmpty();
    }

    @Test
    void onADayTheDatesWithoutTimeComeFirstThenByTimeAndTitle() {
        final Map<String, Object> late = entry("2026-12-10", null, "18:00", "Abend");
        final Map<String, Object> early = entry("2026-12-10", null, "08:00", "Zeugnis");
        final Map<String, Object> allDayB = entry("2026-12-10", null, null, "Bücherei zu");
        final Map<String, Object> allDayA = entry("2026-12-10", null, null, "Adventsbasar");
        assertThat(MonthGrid.on(LocalDate.of(2026, 12, 10), List.of(late, early, allDayB, allDayA))).containsExactly(allDayA, allDayB, early, late);
    }

    @Test
    void monthsUpToTheLastDayOfADateAtLeastOneAtMostTwoYears() {
        assertThat(MonthGrid.months(DECEMBER, List.of())).containsExactly(DECEMBER);
        // a date ending in February: December, January, February — its last day counts, not its first
        assertThat(MonthGrid.months(DECEMBER, List.of(entry("2027-01-30", "2027-02-02", null, "Fahrt"))))
                .containsExactly(DECEMBER, DECEMBER.plusMonths(1), DECEMBER.plusMonths(2));
        // the last month allowed (the 24th, this one counted) and one beyond it: both end at the 24th
        final YearMonth lastAllowed = DECEMBER.plusMonths(MonthGrid.MAX_MONTHS - 1);
        assertThat(MonthGrid.months(DECEMBER, List.of(entry(lastAllowed.atDay(1).toString(), null, null, "Grenze")))).hasSize(MonthGrid.MAX_MONTHS)
                .last().isEqualTo(lastAllowed);
        assertThat(MonthGrid.months(DECEMBER, List.of(entry(lastAllowed.plusMonths(1).atDay(1).toString(), null, null, "Danach"))))
                .hasSize(MonthGrid.MAX_MONTHS).last().isEqualTo(lastAllowed);
    }

    /** An entry as an events block has it (CalendarEvents). */
    private static Map<String, Object> entry(final String date, final String until, final String from, final String title) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("date", date);
        entry.put("until", until);
        entry.put("from", from);
        entry.put("title", title);
        return entry;
    }
}
