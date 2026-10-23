package de.cayu.cms.core.publish.control;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;

/**
 * Detached snapshot of everything the generator needs, loaded in one database session.
 */
public record SiteModel(
        long sequence,
        String siteName,
        String defaultLanguage,
        List<PublishedPage> pages,
        List<MenuLink> mainMenu,
        List<MenuLink> footerMenu
) {

    /** A published page with its public path, e.g. {@code /leistungen/} or {@code /} for the home page. */
    public record PublishedPage(String path, String language, String title, String description, JsonNode blocks,
                                Instant publishedAt) {
    }

    public record MenuLink(String label, String href) {
    }
}
