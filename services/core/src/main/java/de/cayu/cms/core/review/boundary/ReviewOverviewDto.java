package de.cayu.cms.core.review.boundary;

import java.util.List;
import java.util.UUID;

/** For the list of pages: whether the four-eyes principle is on, whether the person asking reviews, and the pages waiting for review. */
public record ReviewOverviewDto(boolean enabled, boolean reviewer, List<UUID> waiting) {
}
