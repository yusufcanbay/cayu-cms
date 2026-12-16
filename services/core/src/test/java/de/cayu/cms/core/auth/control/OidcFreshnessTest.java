package de.cayu.cms.core.auth.control;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OidcFreshnessTest {

    private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);

    @Test
    void signInAtTheLimitCountsOneSecondOlderNot() {
        assertThat(OidcFreshness.isFresh(NOW.minus(OidcFreshness.MAX_AGE), NOW)).isTrue();
        assertThat(OidcFreshness.isFresh(NOW.minus(OidcFreshness.MAX_AGE).minus(ONE_SECOND), NOW)).isFalse();
    }

    @Test
    void justNowCountsWithoutATimeNever() {
        assertThat(OidcFreshness.isFresh(NOW, NOW)).isTrue();
        assertThat(OidcFreshness.isFresh(null, NOW)).isFalse();
    }
}
