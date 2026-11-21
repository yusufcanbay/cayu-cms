package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Guessing is slowed down per name and per sender; after the window it works again. */
class SignInLimiterTest {

    private static final Instant NOW = Instant.parse("2026-11-21T10:00:00Z");

    private final SignInLimiter limiter = new SignInLimiter();

    @Test
    void perNameAndAgainLater() {
        this.limiter.clock = Clock.fixed(NOW, ZoneOffset.UTC);
        for (int attempt = 0; attempt < SignInLimiter.PER_NAME; attempt++) {
            assertThat(this.limiter.allow("kenan", "10.0.0." + attempt)).isTrue();
        }
        assertThat(this.limiter.allow("kenan", "10.0.0.99")).isFalse();
        // somebody else is not affected
        assertThat(this.limiter.allow("yusuf", "10.0.0.99")).isTrue();
        this.limiter.clock = Clock.fixed(NOW.plus(SignInLimiter.WINDOW).plusSeconds(1), ZoneOffset.UTC);
        assertThat(this.limiter.allow("kenan", "10.0.0.99")).isTrue();
        this.limiter.reset();
    }

    @Test
    void perSender() {
        this.limiter.clock = Clock.fixed(NOW, ZoneOffset.UTC);
        for (int attempt = 0; attempt < SignInLimiter.PER_SENDER; attempt++) {
            assertThat(this.limiter.allow("name" + attempt, "192.0.2.1")).isTrue();
        }
        assertThat(this.limiter.allow("noch-einer", "192.0.2.1")).isFalse();
    }
}
