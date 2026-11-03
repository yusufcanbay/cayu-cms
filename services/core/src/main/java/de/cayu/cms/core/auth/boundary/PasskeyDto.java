package de.cayu.cms.core.auth.boundary;

import java.time.Instant;

/**
 * A device of a person: {@code kind} = where the passkey is kept (see PasskeyKinds), translated by the admin.
 * {@code id} is the credential id — not secret, it only names the passkey.
 */
public record PasskeyDto(String id, String kind, Instant createdAt, Instant lastUsedAt) {
}
