package de.cayu.cms.core.update.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Versions as scripts/release.sh tags them — the order and what counts as a fix only. */
class ReleaseTest {

    @Test
    void onlyATagOfThreeNumbersIsAVersion() {
        assertThat(Release.of("v0.1.0")).isEqualTo(new Release(0, 1, 0));
        assertThat(Release.of(" v1.12.3\n")).isEqualTo(new Release(1, 12, 3));
        // like newest_release in scripts/docker.sh: no "v", two numbers, a pre-release or a commit are no version
        assertThat(Release.of("0.1.0")).isNull();
        assertThat(Release.of("v0.1")).isNull();
        assertThat(Release.of("v0.2.0-rc1")).isNull();
        assertThat(Release.of("1d3c0d37")).isNull();
        assertThat(Release.of("")).isNull();
        assertThat(Release.of(null)).isNull();
    }

    @Test
    void writtenBackAsTheTag() {
        assertThat(Release.of("v1.12.3")).hasToString("v1.12.3");
    }

    @Test
    void numbersCountAsNumbersNotAsText() {
        // as text "v0.10.0" < "v0.9.0"
        assertThat(Release.of("v0.10.0")).isGreaterThan(Release.of("v0.9.0"));
        assertThat(Release.of("v1.0.0")).isGreaterThan(Release.of("v0.99.99"));
        assertThat(Release.of("v0.1.2")).isGreaterThan(Release.of("v0.1.1"));
        assertThat(Release.of("v0.1.1")).isEqualByComparingTo(Release.of("v0.1.1"));
    }

    @Test
    void aFixKeepsMajorAndMinor() {
        final Release running = Release.of("v0.1.4");
        assertThat(running.sameSeries(Release.of("v0.1.9"))).isTrue();
        assertThat(running.sameSeries(Release.of("v0.2.0"))).isFalse();
        assertThat(running.sameSeries(Release.of("v1.1.4"))).isFalse();
    }
}
