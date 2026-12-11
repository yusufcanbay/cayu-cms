package de.cayu.cms.core.update.control;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** An update counts as running for half an hour: a moment before still, exactly then the lock is left behind. */
class UpdateLockTimeTest {

    private static final Instant STARTED = Instant.parse("2026-12-11T10:00:00Z");
    /** The smallest step of the clock. */
    private static final Duration STEP = Duration.ofNanos(1);

    @Test
    void theLockHoldsUpToJustBeforeItsTime() {
        final Instant end = STARTED.plus(UpdateLock.AT_MOST);
        assertThat(UpdateLock.stillRunning(STARTED, end.minus(STEP))).as("a moment before").isTrue();
        assertThat(UpdateLock.stillRunning(STARTED, end)).as("exactly then").isFalse();
    }
}
