package de.cayu.cms.core.health.control;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The times of the server's warnings, each exactly at its limit and the smallest step of the clock beyond it. */
class HealthTimesTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    /** The smallest step of the clock. */
    private static final Duration STEP = Duration.ofNanos(1);

    @Test
    void aBackupExactly26HoursOldIsStillFine() {
        final Instant limit = NOW.minus(ServerWatch.BACKUP_MAX_AGE);
        assertThat(ServerWatch.backupTooOld(limit, NOW)).as("exactly that old").isFalse();
        assertThat(ServerWatch.backupTooOld(limit.minus(STEP), NOW)).as("a moment older").isTrue();
    }

    @Test
    void aCertificateHoldingExactly14DaysIsStillFine() {
        final Instant limit = NOW.plus(ServerWatch.CERTIFICATE_MIN_LEFT);
        assertThat(ServerWatch.certificateExpiring(limit, NOW)).as("exactly 14 days left").isFalse();
        assertThat(ServerWatch.certificateExpiring(limit.minus(STEP), NOW)).as("a moment less").isTrue();
    }

    @Test
    void aStandingWarningIsMailedAgainExactlyAfterADay() {
        final Instant mailed = NOW.minus(ServerWarnings.REMIND_AFTER);
        assertThat(ServerWarnings.remindNow(mailed, NOW)).as("exactly a day later").isTrue();
        assertThat(ServerWarnings.remindNow(mailed.plus(STEP), NOW)).as("a moment earlier").isFalse();
    }
}
