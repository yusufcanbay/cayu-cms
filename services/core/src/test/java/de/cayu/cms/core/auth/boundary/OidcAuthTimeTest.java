package de.cayu.cms.core.auth.boundary;

import java.time.Instant;

import jakarta.json.Json;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OidcAuthTimeTest {

    /** 2026-12-16T12:00:00Z in seconds since 1970, as auth_time carries it. */
    private static final long SECONDS = 1_797_422_400L;

    @Test
    void authTimeIsReadAsNumberOrJsonNumberAndMissingIsNone() {
        final Instant expected = Instant.ofEpochSecond(SECONDS);
        assertThat(OidcResource.authTime(SECONDS)).isEqualTo(expected);
        assertThat(OidcResource.authTime(Json.createValue(SECONDS))).isEqualTo(expected);
        assertThat(OidcResource.authTime(null)).isNull();
        assertThat(OidcResource.authTime("1797422400")).isNull();
    }
}
