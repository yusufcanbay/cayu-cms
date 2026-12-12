package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Guessing is slowed down per name and sender, per name and per sender; after the window it works again; floods reset nothing. */
class SignInLimiterTest {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");
    /** Just past the window: earlier attempts no longer count. */
    private static final Duration AFTER_WINDOW = SignInLimiter.WINDOW.plusSeconds(1);
    /** The smallest step of the clock: an attempt counts up to the end of its window, and not a moment longer. */
    private static final Duration JUST_AFTER = Duration.ofNanos(1);
    private static final String VICTIM = "kenan";
    private static final String ATTACKER = "192.0.2.1";
    private static final String OWNER = "198.51.100.7";

    private final SignInLimiter limiter = new SignInLimiter();

    @Test
    void perNameAndSenderAndAgainLater() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME_AND_SENDER; attempt++) {
            assertThat(this.limiter.allow(VICTIM, ATTACKER)).isTrue();
        }
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).isFalse();
        // the person, from their own address, still gets in — a stranger only locks out themselves
        assertThat(this.limiter.allow(VICTIM, OWNER)).isTrue();
        this.at(NOW.plus(AFTER_WINDOW));
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).isTrue();
    }

    @Test
    void resetForgetsTheAttempts() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME_AND_SENDER; attempt++) {
            this.limiter.allow(VICTIM, ATTACKER);
        }
        this.limiter.reset();
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).isTrue();
    }

    @Test
    void resetForgetsTheLimitsPerNameAndPerSender() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME; attempt++) {
            this.limiter.allow(VICTIM, "10.0." + attempt / SignInLimiter.PER_NAME_AND_SENDER + ".1");
        }
        for (int name = 0; name < SignInLimiter.PER_SENDER; name++) {
            this.limiter.allow("name-" + name, ATTACKER);
        }
        this.limiter.reset();
        assertThat(this.limiter.allow(VICTIM, OWNER)).as("the name").isTrue();
        assertThat(this.limiter.allow("name-new", ATTACKER)).as("the sender").isTrue();
    }

    @Test
    void perNameFromManySenders() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME; attempt++) {
            assertThat(this.limiter.allow(VICTIM, "10.0." + attempt / SignInLimiter.PER_NAME_AND_SENDER + ".1")).isTrue();
        }
        assertThat(this.limiter.allow(VICTIM, OWNER)).isFalse();
        // somebody else is not affected
        assertThat(this.limiter.allow("yusuf", OWNER)).isTrue();
    }

    @Test
    void theWindowEndsExactlyAfterItsTime() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME_AND_SENDER; attempt++) {
            this.limiter.allow(VICTIM, ATTACKER);
        }
        this.at(NOW.plus(SignInLimiter.WINDOW));
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).as("at the end of the window").isFalse();
        this.at(NOW.plus(SignInLimiter.WINDOW).plus(JUST_AFTER));
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).as("just after it").isTrue();
    }

    @Test
    void perSender() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_SENDER; attempt++) {
            assertThat(this.limiter.allow("name" + attempt, ATTACKER)).isTrue();
        }
        assertThat(this.limiter.allow("noch-einer", ATTACKER)).isFalse();
    }

    @Test
    void refusedFloodKeepsCounters() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME_AND_SENDER; attempt++) {
            this.limiter.allow(VICTIM, ATTACKER);
        }
        // far more made-up names than the tables hold, all refused by the sender limit
        for (int attempt = 0; attempt <= SignInLimiter.MAX_KEYS; attempt++) {
            this.limiter.allow("erfunden" + attempt, ATTACKER);
        }
        assertThat(this.limiter.allow(VICTIM, ATTACKER)).isFalse();
    }

    @Test
    void fullTableRefusesNewKeysUntilExpired() {
        this.at(NOW);
        for (int attempt = 0; attempt < SignInLimiter.MAX_KEYS; attempt++) {
            assertThat(this.limiter.allow("name" + attempt, "client" + attempt)).isTrue();
        }
        assertThat(this.limiter.allow(VICTIM, OWNER)).isFalse();
        // a known key goes on counting
        assertThat(this.limiter.allow("name0", "client0")).isTrue();
        this.at(NOW.plus(AFTER_WINDOW));
        assertThat(this.limiter.allow(VICTIM, OWNER)).isTrue();
    }

    private void at(final Instant instant) {
        this.limiter.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }
}
