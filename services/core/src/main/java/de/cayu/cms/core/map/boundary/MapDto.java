package de.cayu.cms.core.map.boundary;

import java.util.UUID;

/**
 * A created map: the medium with the picture and the place it shows (for the "plan route" link).
 */
public record MapDto(UUID mediaId, double lat, double lon) {
}
