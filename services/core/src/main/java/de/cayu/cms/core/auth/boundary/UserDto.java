package de.cayu.cms.core.auth.boundary;

import java.time.Instant;
import java.util.UUID;

import de.cayu.cms.core.auth.entity.Role;

/**
 * A person for the admin list: role ADMIN or EDITOR, whether owner, how many passkeys, whether password + code is set up, when a passkey
 * was last used; {@code me} = the one asking.
 */
public record UserDto(UUID id, String name, Role role, boolean owner, int passkeys, boolean password, Instant lastUsedAt, boolean me) {
}
