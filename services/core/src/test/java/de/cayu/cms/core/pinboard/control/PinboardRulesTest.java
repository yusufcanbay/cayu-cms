package de.cayu.cms.core.pinboard.control;

import java.time.LocalDate;
import java.time.Period;
import java.util.Map;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.pinboard.boundary.PinboardNoteDto;
import de.cayu.cms.core.pinboard.boundary.PinboardTextDto;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The rules of a note: its last day exactly at the limit and a day beyond, which links it may have, when it comes first again. */
class PinboardRulesTest {

    /** Any day: the rules only compare days with each other. */
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 26);
    private static final Period ONE_DAY = Period.ofDays(1);
    private static final LocalDate YESTERDAY = TODAY.minus(ONE_DAY);

    @Test
    void hangsOnItsLastDayAndIsOverTheDayAfter() {
        assertThat(PinboardRules.isOver(TODAY, TODAY)).isFalse();
        assertThat(PinboardRules.isOver(YESTERDAY, TODAY)).isTrue();
    }

    @Test
    void lastDayTodayAtTheEarliest() {
        assertThatCode(() -> PinboardRules.checkUntil(TODAY, TODAY)).doesNotThrowAnyException();
        assertThat(code(() -> PinboardRules.checkUntil(YESTERDAY, TODAY))).isEqualTo("pinboard.untilPast");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "https://example.org", " /kontakt/ ", "tel:+49301234", "mailto:info@example.org", "page:0f8fad5b-d9cb-469f-a165-70867728950e", "site:phone"})
    void linksToPagesPhoneMailAndSafeAddresses(final String link) {
        assertThatCode(() -> PinboardRules.checkLink(note(link))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", " JavaScript:alert(1)", "data:text/html,x", "page:keine-id"})
    void refusesLinksThatRunCodeOrLeadNowhere(final String link) {
        assertThat(code(() -> PinboardRules.checkLink(note(link)))).isEqualTo("pinboard.linkUnsafe");
    }

    @Test
    void comesFirstAgainWhenItWasOverOrGoesOnline() {
        // over since yesterday, hung up again
        assertThat(PinboardRules.isPutUpAgain(saved(YESTERDAY, PinboardNoteStatus.PUBLISHED), PinboardNoteStatus.PUBLISHED, TODAY)).isTrue();
        // a draft released
        assertThat(PinboardRules.isPutUpAgain(saved(TODAY, PinboardNoteStatus.DRAFT), PinboardNoteStatus.PUBLISHED, TODAY)).isTrue();
        // only a text corrected, on its last day too, a draft that stays one, or taken off the website: it keeps its place
        assertThat(PinboardRules.isPutUpAgain(saved(TODAY, PinboardNoteStatus.PUBLISHED), PinboardNoteStatus.PUBLISHED, TODAY)).isFalse();
        assertThat(PinboardRules.isPutUpAgain(saved(TODAY, PinboardNoteStatus.DRAFT), PinboardNoteStatus.DRAFT, TODAY)).isFalse();
        assertThat(PinboardRules.isPutUpAgain(saved(TODAY, PinboardNoteStatus.PUBLISHED), PinboardNoteStatus.DRAFT, TODAY)).isFalse();
    }

    private static PinboardNote saved(final LocalDate until, final PinboardNoteStatus status) {
        final PinboardNote note = new PinboardNote();
        note.setVisibleUntil(until);
        note.setStatus(status);
        return note;
    }

    private static PinboardNoteDto note(final String link) {
        return new PinboardNoteDto(null, TODAY, Map.of("de", new PinboardTextDto("Helfer gesucht", "Für das Fest.")), null, link, PinboardNoteStatus.DRAFT, null);
    }

    private static String code(final Runnable check) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, check::run);
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }
}
