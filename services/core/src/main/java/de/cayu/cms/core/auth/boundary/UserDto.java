package de.cayu.cms.core.auth.boundary;

import de.cayu.cms.core.auth.entity.Role;

import java.time.Instant;
import java.util.UUID;

/**
 * A person for the admin list: how many passkeys, when one was last used; {@code me} = the one asking.
 */
public record UserDto(UUID id, String name, Role role, int passkeys, Instant lastUsedAt, boolean me) {
}
