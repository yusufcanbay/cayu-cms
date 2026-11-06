package de.cayu.cms.core.health.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

import de.cayu.cms.core.media.control.MediaConfig;

/** The folder of the media: every upload, every size of a photo and every section of one goes there. */
@Readiness
@ApplicationScoped
public class MediaFolderCheck implements HealthCheck {

    @Inject
    MediaConfig mediaConfig;

    @Override
    public HealthCheckResponse call() {
        return FolderHealth.of(HealthPart.MEDIA, this.mediaConfig.dir());
    }
}
