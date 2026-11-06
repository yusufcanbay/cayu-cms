package de.cayu.cms.core.publish.control;

import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.logging.Log;

/**
 * Where the website's day changes (today's events, dates of templates, spam per day, the date of a post, the new day): the time zone of its
 * country (Settings → Country; a new website gets the one given at the installation). Kept here in memory — read at the start (SiteStartup),
 * set anew when the country is saved — so "today" needs no database. The only place that asks for the current date (ArchitectureTest).
 */
@ApplicationScoped
public class SiteClock {

    private volatile ZoneId zone;

    /** The time zone of the country as stored ("Europe/Berlin"). */
    public void use(final String timeZone) {
        final ZoneId chosen = ZoneId.of(timeZone);
        if (!chosen.equals(this.zone)) {
            Log.infof("time zone of the website: %s", chosen);
        }
        this.zone = chosen;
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
