package de.cayu.cms.core.publish.control;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.vertx.VertxContextSupport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.nio.file.Files;

/**
 * Builds the website at every start: a fresh installation has none yet, and after an update the new theme
 * templates and scripts must reach the published pages (until now only publishing did that).
 */
@ApplicationScoped
public class SiteStartup {

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteGenerator siteGenerator;

    void onStart(@Observes final StartupEvent event) {
        final boolean first = !Files.exists(this.siteConfig.dir().toAbsolutePath().resolve(SiteWriter.CURRENT));
        try {
            VertxContextSupport.subscribeAndAwait(this.siteGenerator::generate);
            Log.info(first ? "no website found — generated the initial one" : "website generated with this version");
        } catch (final Throwable exception) {
            Log.error("website could not be generated at start", exception);
        }
    }
}
