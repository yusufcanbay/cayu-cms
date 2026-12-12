package de.cayu.cms.core.form.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The limits of the forms hold against a spam wave: from many addresses, across many forms, and against a flood of new senders that
 * fills the limiter — that used to clear the limits of the forms too, and the next 30 mails went through.
 */
class RateLimiterTest {

    private static final String FORM = "form-a";
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    /** The smallest step of the clock: an attempt counts up to the end of its window, and not a moment longer. */
    private static final Duration JUST_AFTER = Duration.ofNanos(1);

    private final RateLimiter limiter = new RateLimiter();
    /** New senders so far, each with its own name. */
    private int floods;

    @Test
    void oneSenderMayTryFiveTimes() {
        for (int attempt = 0; attempt < RateLimiter.PER_CLIENT; attempt++) {
            assertThat(this.limiter.allow(FORM, "203.0.113.7")).isTrue();
        }
        assertThat(this.limiter.allow(FORM, "203.0.113.7")).isFalse();
        assertThat(this.limiter.allow(FORM, "203.0.113.8")).as("another sender").isTrue();
    }

    @Test
    void aFormTakesThirtyFromHoweverManySenders() {
        for (int sender = 0; sender < RateLimiter.PER_FORM; sender++) {
            assertThat(this.limiter.allow(FORM, this.address(sender))).isTrue();
        }
        assertThat(this.limiter.allow(FORM, this.address(RateLimiter.PER_FORM))).isFalse();
        assertThat(this.limiter.allow("form-b", this.address(RateLimiter.PER_FORM))).as("another form").isTrue();
    }

    @Test
    void theWebsiteTakesAHundredAcrossAllForms() {
        for (int sender = 0; sender < RateLimiter.PER_SITE; sender++) {
            final String form = "form-" + sender / RateLimiter.PER_FORM;
            assertThat(this.limiter.allow(form, this.address(sender))).isTrue();
        }
        assertThat(this.limiter.allow("form-new", this.address(RateLimiter.PER_SITE))).isFalse();
    }

    @Test
    void aFloodOfNewSendersDoesNotResetTheLimitOfTheForm() {
        for (int sender = 0; sender < RateLimiter.PER_FORM; sender++) {
            this.limiter.allow(FORM, this.address(sender));
        }
        // more new senders than the limiter keeps: it forgets them, but not what the form has had
        for (int sender = 0; sender <= RateLimiter.MAX_CLIENTS; sender++) {
            assertThat(this.limiter.allow(FORM, "flood-" + sender)).isFalse();
        }
        assertThat(this.limiter.allow(FORM, "flood-new")).isFalse();
    }

    @Test
    void aFullListOfSendersIsForgottenExactlyWhenItReachesTheLimit() {
        final String blocked = "203.0.113.7";
        for (int attempt = 0; attempt < RateLimiter.PER_CLIENT; attempt++) {
            this.limiter.allow(FORM, blocked);
        }
        // the others try another form, so the limit of FORM stays free; with the blocked sender the list holds one less than the limit
        this.flood(RateLimiter.MAX_CLIENTS - 2);
        assertThat(this.limiter.allow(FORM, blocked)).as("one below the limit: still known").isFalse();
        this.flood(1);
        assertThat(this.limiter.allow(FORM, blocked)).as("at the limit: forgotten").isTrue();
    }

    @Test
    void resetForgetsEveryLimit() {
        for (int attempt = 0; attempt < RateLimiter.PER_CLIENT; attempt++) {
            this.limiter.allow(FORM, this.address(0));
        }
        for (int sender = 0; sender < RateLimiter.PER_SITE; sender++) {
            this.limiter.allow("form-" + sender / RateLimiter.PER_FORM, this.address(sender));
        }
        this.limiter.reset();
        for (int attempt = 0; attempt < RateLimiter.PER_CLIENT; attempt++) {
            assertThat(this.limiter.allow(FORM, this.address(0))).isTrue();
        }
    }

    @Test
    void ipv6CountsPerNetwork() {
        for (int host = 1; host <= RateLimiter.PER_CLIENT; host++) {
            assertThat(this.limiter.allow(FORM, "2001:db8:1:2::" + host)).isTrue();
        }
        assertThat(this.limiter.allow(FORM, "2001:db8:1:2:ffff:ffff:ffff:ffff")).as("same /64").isFalse();
        assertThat(this.limiter.allow(FORM, "2001:db8:1:3::1")).as("next /64").isTrue();
    }

    @Test
    void senderOfEveryKindOfAddress() {
        assertThat(RateLimiter.sender("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(RateLimiter.sender("2001:db8:1:2::7")).isEqualTo(RateLimiter.sender("2001:0db8:0001:0002:abcd::1"));
        assertThat(RateLimiter.sender("::ffff:203.0.113.7")).as("IPv4 inside IPv6").isEqualTo("203.0.113.7");
        assertThat(RateLimiter.sender("kein-ort")).isEqualTo("kein-ort");
        assertThat(RateLimiter.sender(null)).isEmpty();
    }

    @Test
    void resetForgetsEverything() {
        for (int sender = 0; sender < RateLimiter.PER_FORM; sender++) {
            this.limiter.allow(FORM, this.address(sender));
        }
        this.limiter.reset();
        assertThat(this.limiter.allow(FORM, this.address(0))).isTrue();
    }

    @Test
    void aSenderMayTryAgainJustAfterItsWindow() {
        this.at(NOW);
        for (int attempt = 0; attempt < RateLimiter.PER_CLIENT; attempt++) {
            this.limiter.allow(FORM, "203.0.113.7");
        }
        this.at(NOW.plus(RateLimiter.CLIENT_WINDOW));
        assertThat(this.limiter.allow(FORM, "203.0.113.7")).as("at the end of the window").isFalse();
        this.at(NOW.plus(RateLimiter.CLIENT_WINDOW).plus(JUST_AFTER));
        assertThat(this.limiter.allow(FORM, "203.0.113.7")).as("just after it").isTrue();
    }

    @Test
    void aFormTakesMoreJustAfterItsWindow() {
        this.at(NOW);
        for (int sender = 0; sender < RateLimiter.PER_FORM; sender++) {
            this.limiter.allow(FORM, this.address(sender));
        }
        this.at(NOW.plus(RateLimiter.FORM_WINDOW));
        assertThat(this.limiter.allow(FORM, this.address(RateLimiter.PER_FORM))).as("at the end of the window").isFalse();
        this.at(NOW.plus(RateLimiter.FORM_WINDOW).plus(JUST_AFTER));
        assertThat(this.limiter.allow(FORM, this.address(RateLimiter.PER_FORM))).as("just after it").isTrue();
    }

    @Test
    void theWebsiteTakesMoreJustAfterItsWindow() {
        this.at(NOW);
        for (int sender = 0; sender < RateLimiter.PER_SITE; sender++) {
            this.limiter.allow("form-" + sender / RateLimiter.PER_FORM, this.address(sender));
        }
        // a new form and sender: only the limit of the website can refuse
        this.at(NOW.plus(RateLimiter.SITE_WINDOW));
        assertThat(this.limiter.allow("form-new", this.address(RateLimiter.PER_SITE))).as("at the end of the window").isFalse();
        this.at(NOW.plus(RateLimiter.SITE_WINDOW).plus(JUST_AFTER));
        assertThat(this.limiter.allow("form-new", this.address(RateLimiter.PER_SITE))).as("just after it").isTrue();
    }

    private void at(final Instant instant) {
        this.limiter.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }

    private String address(final int number) {
        return "198.51." + number / 256 + "." + number % 256;
    }

    /** New senders on another form — each one is kept in the list, allowed or not. */
    private void flood(final int senders) {
        for (int sender = 0; sender < senders; sender++) {
            this.limiter.allow("form-flood", "flood-" + this.floods++);
        }
    }
}
