package de.cayu.cms.core.accessibility.boundary;

import java.util.List;
import java.util.UUID;

import de.cayu.cms.core.accessibility.control.AccessibilityHint;
import de.cayu.cms.core.content.entity.PageType;

/** One page in one view with its accessibility hints (none: nothing to do there). */
public record PageHintsDto(UUID pageId, PageType type, String view, String title, String slug, List<AccessibilityHint> hints) {
}
