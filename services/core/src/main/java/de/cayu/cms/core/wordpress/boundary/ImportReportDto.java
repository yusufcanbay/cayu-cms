package de.cayu.cms.core.wordpress.boundary;

import java.util.List;

/**
 * What an import took over (all as drafts), how many pages and posts it skipped (trash, revisions …) and what it
 * left out within the content, per page — in German, for the person importing.
 */
public record ImportReportDto(int pages, int posts, int media, int menus, int skipped, List<String> warnings) {
}
