package de.cayu.cms.core.publish.control;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.vertx.VertxContextSupport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.nio.file.Files;

/**
 * A fresh installation has no website yet — build it once at startup so the web server has something to serve.
 */
@ApplicationScoped
public class SiteStartup {

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteGenerator siteGenerator;

    void onStart(@Observes final StartupEvent event) {
        if (Files.exists(this.siteConfig.dir().toAbsolutePath().resolve(SiteWriter.CURRENT))) {
            return;
        }
        try {
            VertxContextSupport.subscribeAndAwait(this.siteGenerator::generate);
            Log.info("no website found — generated the initial one");
        } catch (final Throwable e) {
            Log.error("initial website could not be generated", e);
        }
    }
}
