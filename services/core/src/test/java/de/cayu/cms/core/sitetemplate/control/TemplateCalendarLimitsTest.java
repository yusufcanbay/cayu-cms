package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.time.LocalDate;
import java.util.Map;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventStatus;
import de.cayu.cms.core.event.entity.RepeatEvery;

import static org.assertj.core.api.Assertions.assertThat;

/** Dates a template takes along, counted in days from today: exactly at the limit taken, one day beyond left out. */
class TemplateCalendarLimitsTest {

    /** Any day: the template counts from it. */
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);
    private static final String LANGUAGE = "de";
    /** Further languages of a template (format 14). */
    private static final String EASY = "de-x-easy";
    private static final String ENGLISH = "en";
    private static final String FRENCH = "fr";

    private final TemplateCalendar calendar = new TemplateCalendar();
    private final ValidatorFactory validation = Validation.buildDefaultValidatorFactory();

    TemplateCalendarLimitsTest() {
        this.calendar.objectMapper = JsonMapper.builder().build();
        this.calendar.validator = this.validation.getValidator();
    }

    @AfterEach
    void closeValidation() {
        this.validation.close();
    }

    @Test
    void aDateOfSeveralDaysKeepsItsLastDayCountedFromToday() {
        final Event days = on(TODAY.plusDays(2));
        days.setEndDate(TODAY.plusDays(4));
        assertThat(this.calendar.event(days, LANGUAGE, Map.of(), TODAY).path(TemplateJson.UNTIL).asString()).isEqualTo("$date:+4");
    }

    @Test
    void aDateOfATemplateThatIsNotCompleteOrAgainstTheRulesIsLeftOut() {
        // no title; an end before the first day; a repetition CaYu does not know — each only this date goes, the template stays
        assertThat(this.read(this.given("$date:+1", null, null))).isNull();
        assertThat(this.read(this.given("$date:+3", "$date:+2", "Termin"))).isNull();
        final ObjectNode yearly = this.given("$date:+1", null, "Termin");
        yearly.putObject(TemplateJson.REPEAT).put(TemplateJson.EVERY, "YEARLY").put(TemplateJson.UNTIL, "$date:+30");
        assertThat(this.read(yearly)).isNull();
        assertThat(this.read(this.given("$date:+1", "$date:+2", "Termin")).dto().endDate()).isEqualTo(TODAY.plusDays(2));
    }

    private TemplateCalendar.TemplateEvent read(final ObjectNode given) {
        return this.calendar.event(given, LANGUAGE, EventStatus.DRAFT, TODAY);
    }

    /** A date of a template: its first day, its last (or none), its title in German (or none). */
    private ObjectNode given(final String date, final String until, final String title) {
        final ObjectNode given = JsonMapper.builder().build().createObjectNode().put(TemplateJson.DATE, date);
        if (until != null) {
            given.put(TemplateJson.UNTIL, until);
        }
        if (title != null) {
            given.put(TemplateJson.TITLE, title);
        }
        return given;
    }

    @Test
    void aDateAheadUpToTheLimit() {
        assertThat(this.calendar.event(on(TODAY.plusDays(TemplateCalendar.MAX_DAYS)), LANGUAGE, Map.of(), TODAY)).isNotNull();
        assertThat(this.calendar.event(on(TODAY.plusDays(TemplateCalendar.MAX_DAYS + 1)), LANGUAGE, Map.of(), TODAY)).isNull();
    }

    @Test
    void aRepetitionStartedUpToTheLimitAgo() {
        // still running today, but started long ago: its first day must fit into the template as well
        assertThat(this.calendar.event(repeatedUntilToday(TODAY.minusDays(TemplateCalendar.MAX_DAYS)), LANGUAGE, Map.of(), TODAY)).isNotNull();
        assertThat(this.calendar.event(repeatedUntilToday(TODAY.minusDays(TemplateCalendar.MAX_DAYS + 1)), LANGUAGE, Map.of(), TODAY)).isNull();
    }

    private static Event on(final LocalDate day) {
        final Event event = new Event();
        event.setStartDate(day);
        event.getTitles().put(LANGUAGE, "Termin");
        return event;
    }

    private static Event repeatedUntilToday(final LocalDate start) {
        final Event event = on(start);
        event.setRepeat(RepeatEvery.WEEKLY, TODAY);
        return event;
    }

    @Test
    void textsInEachLanguageOfTheTemplateOrOneForTheMainLanguage() {
        final ObjectNode given = this.given("$date:+1", null, null);
        // a key that is no language and an empty text are left out (a template edited by hand)
        given.putObject(TemplateJson.TITLE).put(LANGUAGE, "Sportfest").put(EASY, "Sport-Fest").put(ENGLISH, "Sports day").put("not a language", "x")
                .put(FRENCH, " ");
        given.put(TemplateJson.PLACE, "Sportplatz");
        final TemplateCalendar.TemplateEvent read = this.read(given);
        assertThat(read.dto().titles()).containsExactly(Map.entry(LANGUAGE, "Sportfest"), Map.entry(EASY, "Sport-Fest"), Map.entry(ENGLISH, "Sports day"));
        assertThat(read.dto().places()).containsExactly(Map.entry(LANGUAGE, "Sportplatz"));
        assertThat(read.dto().notes()).isEmpty();
    }

    @Test
    void writtenAsOneTextOnlyWhileTheDateHasNothingButTheMainLanguage() {
        final Event event = on(TODAY.plusDays(1));
        event.getPlaces().put(LANGUAGE, "Aula");
        final ObjectNode german = this.calendar.event(event, LANGUAGE, Map.of(), TODAY);
        assertThat(german.path(TemplateJson.TITLE).isString()).isTrue();
        assertThat(german.path(TemplateJson.PLACE).asString()).isEqualTo("Aula");
        assertThat(german.has(TemplateJson.NOTE)).isFalse();
        event.getTitles().put(EASY, "Ein Termin");
        final ObjectNode both = this.calendar.event(event, LANGUAGE, Map.of(), TODAY);
        assertThat(both.path(TemplateJson.TITLE).path(EASY).asString()).isEqualTo("Ein Termin");
        assertThat(both.path(TemplateJson.TITLE).path(LANGUAGE).asString()).isEqualTo("Termin");
        // read back, the template brings the same texts again
        assertThat(this.read(both).dto().titles()).isEqualTo(event.getTitles());
    }
}
