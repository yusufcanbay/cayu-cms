package de.cayu.cms.core.setting.boundary;

import java.util.UUID;

/**
 * Page shown at the root of every language; {@code null} = none.
 */
public record HomePageDto(UUID pageId) {
}
