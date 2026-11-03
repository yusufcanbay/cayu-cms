package de.cayu.cms.core.publish.control;

import java.nio.file.Path;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "cayu.site")
public interface SiteConfig {

    /** Root folder of the public website; the web server serves {@code <dir>/current}. */
    Path dir();

    /** Public address without trailing slash, e.g. {@code https://meine-praxis.de}; used for canonical/sitemap. */
    String baseUrl();
}
