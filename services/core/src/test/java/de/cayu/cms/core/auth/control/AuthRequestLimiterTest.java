package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuthRequestLimiterTest {

    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");
    /** The smallest step of the clock: a request counts up to the end of its window, and not a moment longer. */
    private static final Duration JUST_AFTER = Duration.ofNanos(1);
    private static final String SENDER = "192.0.2.1";
    private static final String OTHER = "198.51.100.7";
    /** Two addresses in one IPv6 /64 network: one connection, one sender. */
    private static final String IPV6_ONE = "2001:db8:1:2::1";
    private static final String IPV6_SAME_NETWORK = "2001:db8:1:2::ffff";

    private final AuthRequestLimiter limiter = new AuthRequestLimiter();

    @Test
    void theLimitHoldsAtItsBoundaryPerSender() {
        this.at(NOW);
        this.useUp(SENDER);
        // the request one beyond the limit is refused, another sender is not affected
        assertThat(this.limiter.allow(SENDER)).isFalse();
        assertThat(this.limiter.allow(OTHER)).isTrue();
    }

    @Test
    void requestsCountUntilTheEndOfTheWindow() {
        this.at(NOW);
        this.useUp(SENDER);
        this.at(NOW.plus(AuthRequestLimiter.WINDOW));
        assertThat(this.limiter.allow(SENDER)).isFalse();
        this.at(NOW.plus(AuthRequestLimiter.WINDOW).plus(JUST_AFTER));
        assertThat(this.limiter.allow(SENDER)).isTrue();
    }

    @Test
    void oneIpv6NetworkIsOneSender() {
        this.at(NOW);
        this.useUp(IPV6_ONE);
        assertThat(this.limiter.allow(IPV6_SAME_NETWORK)).isFalse();
    }

    @Test
    void aFullTableStartsAgainButNotForAKnownSender() {
        this.at(NOW);
        this.useUp(SENDER);
        for (int sender = 1; sender < AuthRequestLimiter.MAX_SENDERS; sender++) {
            this.limiter.allow("10.0." + sender / 256 + "." + sender % 256);
        }
        // the table is full: a known sender keeps its count
        assertThat(this.limiter.allow(SENDER)).isFalse();
        // a new one empties it — the limited sender starts again
        assertThat(this.limiter.allow(OTHER)).isTrue();
        assertThat(this.limiter.allow(SENDER)).isTrue();
    }

    @Test
    void resetForgetsTheRequests() {
        this.at(NOW);
        this.useUp(SENDER);
        this.limiter.reset();
        assertThat(this.limiter.allow(SENDER)).isTrue();
    }

    private void useUp(final String sender) {
        for (int request = 0; request < AuthRequestLimiter.PER_SENDER; request++) {
            assertThat(this.limiter.allow(sender)).isTrue();
        }
    }

    private void at(final Instant instant) {
        this.limiter.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }
}
