package de.cayu.cms.core.publish.control;

import java.nio.file.Files;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Uni;

/**
 * Builds the website at every start: a fresh installation has none yet, and after an update the new theme
 * templates and scripts must reach the published pages (until now only publishing did that). And every night just
 * after midnight in the time zone of the website (CAYU_TIME_ZONE): the pages are plain HTML and cannot know the day,
 * so only a new build lets the dates of the day before disappear from the events blocks.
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

    /** Every night at 0:01 of the website's day: past dates must leave the events blocks, and plain HTML does not know the day. */
    @Scheduled(cron = "0 1 0 * * ?", timeZone = "${cayu.site.time-zone}")
    public Uni<Void> nightly() {
        final Uni<Void> generated = this.siteGenerator.generate();
        return generated
                .invoke(() -> Log.info("website generated for the new day"))
                .onFailure().invoke(exception -> Log.warnf("website could not be generated for the new day: %s",
                        exception.getMessage()))
                .onFailure().recoverWithNull();
    }
}
