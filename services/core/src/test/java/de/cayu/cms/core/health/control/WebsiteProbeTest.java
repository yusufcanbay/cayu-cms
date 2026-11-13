package de.cayu.cms.core.health.control;

import java.net.URI;
import java.time.Duration;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

import static org.assertj.core.api.Assertions.assertThat;

/** The website asked at an address: an answer, a refused HTTPS connection, no answer at all. */
@QuarkusTest
class WebsiteProbeTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Inject
    WebsiteProbe websiteProbe;

    @Test
    void aWebsiteThatAnswers() {
        final WebsiteProbe.Answer answer = this.websiteProbe.ask(URI.create("http://localhost:8091/q/health/live")).await().atMost(WAIT);
        assertThat(answer.reachable()).isTrue();
        assertThat(answer.validUntil()).isNull();
    }

    @Test
    void httpsToAServerWithoutItIsACertificateProblem() {
        final WebsiteProbe.Answer answer = this.websiteProbe.ask(URI.create("https://localhost:8091/")).await().atMost(WAIT);
        assertThat(answer.reachable()).isFalse();
        assertThat(answer.certificateInvalid()).isTrue();
    }

    @Test
    void aPortWhereNothingListens() {
        final WebsiteProbe.Answer answer = this.websiteProbe.ask(URI.create("http://localhost:1/")).await().atMost(WAIT);
        assertThat(answer.reachable()).isFalse();
        assertThat(answer.certificateInvalid()).isFalse();
    }
}
