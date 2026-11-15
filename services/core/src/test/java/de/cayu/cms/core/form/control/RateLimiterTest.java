package de.cayu.cms.core.form.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The limits of the forms hold against a spam wave: from many addresses, across many forms, and against a flood of new senders that
 * fills the limiter — that used to clear the limits of the forms too, and the next 30 mails went through.
 */
class RateLimiterTest {

    private static final String FORM = "form-a";

    private final RateLimiter limiter = new RateLimiter();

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

    private String address(final int number) {
        return "198.51." + number / 256 + "." + number % 256;
    }
}
