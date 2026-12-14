package de.cayu.cms.core.publish.boundary;

import java.util.UUID;

/**
 * The frame for other programs under the same domain (e.g. a shop): switched on or not, and the pages whose texts such a program needs —
 * terms, right of withdrawal, privacy (assets/legal-<lang>.json). Each page freely chosen; null: none.
 */
public record FrameDto(Boolean enabled, UUID terms, UUID withdrawal, UUID privacy) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public FrameDto {
        enabled = Boolean.TRUE.equals(enabled);
    }

}
