package de.cayu.cms.core.publish.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The newest build counts: none yet is not ok, a failure after a success is not, a success after a failure is again. */
class SiteBuildsTest {

    @Test
    void theNewestBuildCounts() throws InterruptedException {
        final SiteBuilds builds = new SiteBuilds();
        assertThat(builds.last().ok()).isFalse();
        builds.succeeded();
        assertThat(builds.last().ok()).isTrue();
        Thread.sleep(2);
        builds.failed();
        assertThat(builds.last().ok()).isFalse();
        assertThat(builds.last().succeededAt()).isNotNull();
        Thread.sleep(2);
        builds.succeeded();
        assertThat(builds.last().ok()).isTrue();
    }
}
