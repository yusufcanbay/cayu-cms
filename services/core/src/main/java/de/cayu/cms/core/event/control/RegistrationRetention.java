package de.cayu.cms.core.event.control;

import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduler;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.publish.control.SiteClock;

/**
 * The people who signed up for a date are kept only for a while after its last day (setting {@link RegistrationSettings}, GDPR: no longer than needed):
 * deleted once a day after midnight of the website (deleteOld).
 */
@ApplicationScoped
public class RegistrationRetention {

    @Inject
    RegistrationRepository registrationRepository;

    @Inject
    RegistrationSettings registrationSettings;

    @Inject
    SiteClock siteClock;

    @Inject
    Scheduler scheduler;

    /** The job deleting at midnight of the website. */
    static final String JOB = "registration-retention";
    /** Every day at 0:00 (second, minute, hour, day of month, month, day of week) — in the time zone of the website, set with the job. */
    private static final String MIDNIGHT = "0 0 0 * * ?";

    /**
     * Planned anew whenever the website's day starts at another moment (SiteClock): at the start — then also once at once, so a server that was off at
     * midnight still deletes in time — and when the country gets another time zone. Changes nothing on the website: a date that is over shows no places.
     */
    void plan(@Observes final SiteClock.ZoneChanged changed) {
        this.scheduler.unscheduleJob(JOB);
        this.scheduler.newJob(JOB).setCron(MIDNIGHT).setTimeZone(changed.zone().getId()).setAsyncTask(_ -> this.deleteOld()).schedule();
        Log.infof("registrations of past dates: deleted daily at midnight %s", changed.zone());
        if (changed.first()) {
            // not waited for: the start goes on, a failure is logged by deleteOld; on a Vert.x context — the start runs on main, and the session needs one
            VertxContextSupport.subscribe(() -> this.deleteOld().toMulti(),
                    subscription -> subscription.with(_ -> { }, failure -> Log.warnf("registrations of past dates not deleted at the start: %s", failure.getMessage())));
        }
    }

    Uni<Void> deleteOld() {
        // deferred: a session that cannot be opened fails the Uni (logged below) instead of throwing at the caller — at the start that is SiteClock.use
        final Uni<RegistrationSettingsDto> settings = Uni.createFrom().deferred(this.registrationSettings::get);
        return settings.flatMap(this::deleteAfter).replaceWithVoid()
                .onFailure().recoverWithUni(failure -> {
                    Log.warnf("registrations of past dates not deleted: %s", failure.getMessage());
                    return Uni.createFrom().voidItem();
                });
    }

    /** Deleted when the last day of the date lies more than {@code keepDays} days back — how many. */
    Uni<Integer> deleteAfter(final RegistrationSettingsDto settings) {
        final LocalDate limit = this.siteClock.today().minusDays(settings.keepDays());
        final Uni<Integer> deleted = this.deleteEndedBefore(limit);
        return deleted.invoke(count -> {
            if (count > 0) {
                Log.infof("%d registration(s) of dates ended more than %d days ago deleted", count, settings.keepDays());
            }
        });
    }

    @WithTransaction
    Uni<Integer> deleteEndedBefore(final LocalDate limit) {
        return this.registrationRepository.deleteOfDatesEndedBefore(limit);
    }
}
