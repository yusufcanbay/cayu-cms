package de.cayu.cms.core.content.control;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.content.entity.PageRevision;

import static org.assertj.core.api.Assertions.assertThat;

/** Saves of one person go into one version while less than ten minutes passed since it began; exactly then a new one begins. */
class SaveSessionTest {

    private static final Instant STARTED = Instant.parse("2026-12-11T10:00:00Z");
    /** The smallest step of the clock. */
    private static final Duration JUST_BEFORE = Duration.ofNanos(1);

    @Test
    void aVersionTakesSavesUpToJustBeforeItsTime() {
        final Instant end = STARTED.plus(PageRevisions.SAVE_SESSION);
        assertThat(PageRevision.withinSession(STARTED, end.minus(JUST_BEFORE), PageRevisions.SAVE_SESSION)).as("just before the end").isTrue();
        assertThat(PageRevision.withinSession(STARTED, end, PageRevisions.SAVE_SESSION)).as("at the end: a new version").isFalse();
    }
}
