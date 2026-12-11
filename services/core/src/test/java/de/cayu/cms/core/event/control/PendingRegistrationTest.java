package de.cayu.cms.core.event.control;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The link to confirm a registration holds exactly a day: at the end of it still, the smallest step of the clock later no more. */
class PendingRegistrationTest {

    private static final Instant SENT = Instant.parse("2026-12-11T10:00:00Z");
    /** The smallest step of the clock. */
    private static final Duration JUST_AFTER = Duration.ofNanos(1);

    @Test
    void linkHoldsExactlyADay() {
        assertThat(RegistrationService.stillValid(SENT, SENT)).as("right away").isTrue();
        assertThat(RegistrationService.stillValid(SENT, SENT.plus(RegistrationService.PENDING_VALID))).as("at the end of the day").isTrue();
        assertThat(RegistrationService.stillValid(SENT, SENT.plus(RegistrationService.PENDING_VALID).plus(JUST_AFTER))).as("just after it").isFalse();
    }
}
