package de.cayu.cms.core.publish.boundary;

import java.util.UUID;

/**
 * The frame for other programs under the same domain (e.g. a shop): switched on or not, and the pages whose texts such a program needs —
 * terms, right of withdrawal, privacy (assets/legal-<lang>.json). Each page freely chosen; null: none.
 */
public record FrameDto(boolean enabled, UUID terms, UUID withdrawal, UUID privacy) {
}
