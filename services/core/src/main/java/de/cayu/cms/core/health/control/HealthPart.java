package de.cayu.cms.core.health.control;

import java.util.Locale;

/** What is checked behind the website — the names of the checks, shared with the admin, which shows each (contracts/lists.json healthParts). */
public enum HealthPart {
    /** The database answers. */
    DATABASE,
    /** The folder of the published website can be written to, with room left. */
    WEBSITE,
    /** The folder of the media can be written to, with room left. */
    MEDIA,
    /** The website could be built the last time. */
    BUILD;

    /** "database" — the name in /q/health and for the admin. */
    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
