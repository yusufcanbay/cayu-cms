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

    /** Private networks, never limited: this machine, a LAN, a VPN with IPv6 of its own (first address of fc00::/7 and the last one, fdff:…). */
    private static final String[] PRIVATE = { "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.65.1", "169.254.1.1", "::1", "fc00::1",
            "fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff", "fe80::1" };
    /** Just outside the private networks: limited like everybody (172.32/12 after 172.16/12, fe00:: after fd…, 2001:db8:: a public range). */
    private static final String[] PUBLIC = { "172.32.0.1", "11.0.0.1", "fe00::1", "fbff::1", "2001:db8::1" };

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
            this.limiter.allow("11.0." + sender / 256 + "." + sender % 256);
        }
        // the table is full: a known sender keeps its count
        assertThat(this.limiter.allow(SENDER)).isFalse();
        // a new one empties it — the limited sender starts again
        assertThat(this.limiter.allow(OTHER)).isTrue();
        assertThat(this.limiter.allow(SENDER)).isTrue();
    }

    @Test
    void privateNetworksAreNotLimited() {
        this.at(NOW);
        for (final String address : PRIVATE) {
            assertThat(AuthRequestLimiter.privateNetwork(address)).as(address).isTrue();
        }
        for (final String address : PUBLIC) {
            assertThat(AuthRequestLimiter.privateNetwork(address)).as(address).isFalse();
        }
        assertThat(AuthRequestLimiter.privateNetwork(null)).isFalse();
        assertThat(AuthRequestLimiter.privateNetwork("kein-adresse")).isFalse();
        for (int request = 0; request <= AuthRequestLimiter.PER_SENDER; request++) {
            assertThat(this.limiter.allow(PRIVATE[0])).isTrue();
        }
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
