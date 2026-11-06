package de.cayu.cms.core.health.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

import de.cayu.cms.core.publish.control.SiteConfig;

/** The folder of the published website (releases/ and current): every build writes there. */
@Readiness
@ApplicationScoped
public class WebsiteFolderCheck implements HealthCheck {

    @Inject
    SiteConfig siteConfig;

    @Override
    public HealthCheckResponse call() {
        return FolderHealth.of(HealthPart.WEBSITE, this.siteConfig.dir());
    }
}
