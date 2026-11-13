package de.cayu.cms.core.health.control;

import java.util.Locale;

/**
 * What is checked behind the website — the names of the checks, shared with the admin, which shows each (contracts/lists.json healthParts). The
 * first four Docker reads at /q/health/ready (an update goes back when one is down); the others only warn (ServerWatch, ServerWarnings): an old
 * backup must not make a new version fail.
 */
public enum HealthPart {
    /** The database answers. */
    DATABASE,
    /** The folder of the published website can be written to, with room left. */
    WEBSITE,
    /** The folder of the media can be written to, with room left. */
    MEDIA,
    /** The website could be built the last time. */
    BUILD,
    /** The disk of the server has room left — warned of long before the folders are full. */
    DISK,
    /** The last backup is from last night (only on a server). */
    BACKUP,
    /** The website answers from outside, at its own address (only on a server). */
    OUTSIDE,
    /** The HTTPS certificate of the website is valid for a while yet (only on a server). */
    CERTIFICATE;

    /** "database" — the name in /q/health and for the admin. */
    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
