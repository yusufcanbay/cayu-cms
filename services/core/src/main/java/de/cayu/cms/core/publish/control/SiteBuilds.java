package de.cayu.cms.core.publish.control;

import java.time.Instant;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * When the website was last built, and whether that worked — at the start, after publishing, for a new day. The state of the server shows it
 * (health/control/BuildCheck), and an update goes back when the new version cannot build the website.
 */
@ApplicationScoped
public class SiteBuilds {

    /** The last build that worked and the last one that failed; null: none yet. */
    public record Last(Instant succeededAt, Instant failedAt) {

        /** The newest build worked. */
        public boolean ok() {
            if (this.succeededAt == null) {
                return false;
            }
            return this.failedAt == null || this.succeededAt.isAfter(this.failedAt);
        }
    }

    private volatile Last last = new Last(null, null);

    public void succeeded() {
        this.last = new Last(Instant.now(), this.last.failedAt());
    }

    public void failed() {
        this.last = new Last(this.last.succeededAt(), Instant.now());
    }

    public Last last() {
        return this.last;
    }
}
