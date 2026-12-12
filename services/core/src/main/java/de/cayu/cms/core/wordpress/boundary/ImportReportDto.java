package de.cayu.cms.core.wordpress.boundary;

import java.util.List;

/**
 * What an import took over (all as drafts), how many pages and posts it skipped (trash, revisions …) and what it
 * left out within the content, per page — named by kind, the admin has the texts. {@code color}: the colour of the old website as "#rrggbb"
 * (null: the export has none) — the admin offers it for the design. {@code siteTitle}: the name of the old website; {@code template}: the key of the
 * own website template the import became (null: it went into the new version being worked on).
 */
public record ImportReportDto(int pages, int posts, int media, int menus, int skipped, List<ImportWarningDto> warnings, String color, String siteTitle,
                              String template) {

    /** The same report, for what became an own website template (its key). */
    public ImportReportDto asTemplate(final String key) {
        return new ImportReportDto(this.pages, this.posts, this.media, this.menus, this.skipped, this.warnings, this.color, this.siteTitle, key);
    }
}
