package de.cayu.cms.core.publish.control;

import java.nio.file.Path;
import java.time.ZoneId;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "cayu.site")
public interface SiteConfig {

    /** Root folder of the public website; the web server serves {@code <dir>/current}. */
    Path dir();

    /** Public address without trailing slash, e.g. {@code https://meine-praxis.de}; used for canonical/sitemap. */
    String baseUrl();

    /**
     * Where the website's day changes (today's events, dates of templates, spam per day, the nightly run) — wherever the
     * server runs: {@code CAYU_TIME_ZONE}, e.g. {@code Europe/Berlin}, {@code America/New_York}, {@code Europe/Istanbul}.
     */
    ZoneId timeZone();
}
