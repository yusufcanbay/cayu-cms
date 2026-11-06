package de.cayu.cms.core.health.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.HealthCheckResponseBuilder;
import org.eclipse.microprofile.health.Readiness;

import de.cayu.cms.core.publish.control.SiteBuilds;

/**
 * The website could be built the last time (at the start, after publishing, for a new day) — a new version that starts but cannot build the
 * website is not ready, and an update goes back. When it fails, the website built before stays online.
 */
@Readiness
@ApplicationScoped
public class BuildCheck implements HealthCheck {

    /** In the data of the check: when the website was last built. */
    static final String BUILT_AT = "builtAt";

    @Inject
    SiteBuilds siteBuilds;

    @Override
    public HealthCheckResponse call() {
        final SiteBuilds.Last last = this.siteBuilds.last();
        final HealthCheckResponseBuilder response = HealthCheckResponse.named(HealthPart.BUILD.key());
        if (last.succeededAt() != null) {
            response.withData(BUILT_AT, last.succeededAt().toString());
        }
        if (last.ok()) {
            return response.up().build();
        }
        return response.down().withData(FolderHealth.PROBLEM, HealthProblem.BUILD_FAILED.key()).build();
    }
}
