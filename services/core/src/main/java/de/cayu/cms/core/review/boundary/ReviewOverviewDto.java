package de.cayu.cms.core.review.boundary;

import java.util.List;
import java.util.UUID;

import de.cayu.cms.core.area.control.Area;

/** For the list of pages: whether the four-eyes principle is on, whether the person asking reviews, and the pages waiting for review. */
public record ReviewOverviewDto(boolean enabled, boolean reviewer, List<UUID> waiting) {

    /** Only the waiting pages of this area. */
    ReviewOverviewDto in(final Area area) {
        return new ReviewOverviewDto(this.enabled, this.reviewer, this.waiting.stream().filter(area::contains).toList());
    }
}
