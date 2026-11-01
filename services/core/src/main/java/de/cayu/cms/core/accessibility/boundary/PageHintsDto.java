package de.cayu.cms.core.accessibility.boundary;

import de.cayu.cms.core.accessibility.control.AccessibilityHint;
import de.cayu.cms.core.content.entity.PageType;

import java.util.List;
import java.util.UUID;

/** One page in one view with its accessibility hints (none: nothing to do there). */
public record PageHintsDto(UUID pageId, PageType type, String view, String title, String slug, List<AccessibilityHint> hints) {
}
