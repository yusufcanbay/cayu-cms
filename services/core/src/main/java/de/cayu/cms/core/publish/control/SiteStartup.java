package de.cayu.cms.core.publish.control;

import java.nio.file.Files;
import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.country.control.CountryService;

/**
 * Builds the website at every start: a fresh installation has none yet, and after an update the new theme templates and scripts must reach the
 * published pages (until now only publishing did that). And again as soon as a new day begins in the time zone of the website (SiteClock): the
 * pages are plain HTML and cannot know the day, so only a new build lets the dates of the day before disappear from the events blocks.
 */
@ApplicationScoped
public class SiteStartup {

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    SiteClock siteClock;

    @Inject
    CountryService countryService;

    /** The day the website was last built for — a new one makes it anew (newDay). */
    private volatile LocalDate builtFor;

    void onStart(@Observes final StartupEvent event) {
        final boolean first = !Files.exists(this.siteConfig.dir().toAbsolutePath().resolve(SiteWriter.CURRENT));
        try {
            // the time zone first: the build already writes dates of today
            final CountryDto country = VertxContextSupport.subscribeAndAwait(this.countryService::current);
            this.siteClock.use(country.timeZone());
            this.builtFor = this.siteClock.today();
            VertxContextSupport.subscribeAndAwait(this.siteGenerator::generate);
            Log.info(first ? "no website found — generated the initial one" : "website generated with this version");
        } catch (final Throwable exception) {
            Log.error("website could not be generated at start", exception);
        }
    }

    /**
     * Every minute: has a new day begun on the website? Then it is built anew — just after midnight in its time zone, also right after the
     * time zone was changed. Only a comparison of two dates while the day stays the same.
     */
    @Scheduled(every = "1m", delayed = "1m")
    public Uni<Void> newDay() {
        final LocalDate today = this.siteClock.today();
        if (today.equals(this.builtFor)) {
            return Uni.createFrom().voidItem();
        }
        return this.builtForDay(today);
    }

    /** The website made anew for this day — a failure is logged, the website of the day before stays online. */
    public Uni<Void> builtForDay(final LocalDate day) {
        // set before: a build taking longer than a minute is not started a second time; failed → the day before again, tried the next minute
        final LocalDate before = this.builtFor;
        this.builtFor = day;
        final Uni<Void> generated = this.siteGenerator.generate();
        return generated
                .invoke(() -> Log.infof("website generated for the new day %s", day))
                .onFailure().invoke(exception -> {
                    this.builtFor = before;
                    Log.warnf("website could not be generated for the new day, tried again in a minute: %s", exception.getMessage());
                })
                // logged above; the next minute tries again
                .onFailure().recoverWithNull();
    }
}
