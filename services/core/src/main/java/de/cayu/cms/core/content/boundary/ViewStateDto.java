package de.cayu.cms.core.content.boundary;

import java.util.List;

/**
 * State of one language view of a page: published or not, and what is still missing before it can be.
 */
public record ViewStateDto(boolean published, List<MissingTextDto> missing) {
}
