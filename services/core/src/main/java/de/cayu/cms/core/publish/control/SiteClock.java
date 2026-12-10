package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

/**
 * Where the website's day changes (today's events, dates of templates, spam per day, the date of a post, the new day): the time zone of its
 * country (Settings → Country; a new website gets the one given at the installation). Kept here in memory — read at the start (SiteStartup),
 * set anew when the country is saved — so "today" needs no database. The only place that asks for the current date (ArchitectureTest).
 */
@ApplicationScoped
public class SiteClock {

    private volatile ZoneId zone;

    @Inject
    Event<ZoneChanged> zoneChanged;

    /** Told when the website's day starts at another moment: read at the start ({@code first}) or another country saved. */
    public record ZoneChanged(ZoneId zone, boolean first) {
    }

    /** The time zone of the country as stored ("Europe/Berlin"). */
    public void use(final String timeZone) {
        final ZoneId chosen = ZoneId.of(timeZone);
        final ZoneId before = this.zone;
        this.zone = chosen;
        if (!chosen.equals(before)) {
            Log.infof("time zone of the website: %s", chosen);
            this.zoneChanged.fire(new ZoneChanged(chosen, before == null));
        }
    }

    public ZoneId zone() {
        final ZoneId current = this.zone;
        if (current == null) {
            // read at the start before anything else runs (SiteStartup.onStart) — without it no date would be right
            throw new IllegalStateException("the time zone of the website is not read yet");
        }
        return current;
    }

    /** Today on the website — the day in its time zone, not in UTC or in the zone of the server (a post published at 0:30 in Berlin is of that day). */
    public LocalDate today() {
        return LocalDate.now(this.zone());
    }
}
