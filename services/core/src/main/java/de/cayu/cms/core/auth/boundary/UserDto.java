package de.cayu.cms.core.auth.boundary;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import de.cayu.cms.core.auth.entity.Role;

/**
 * A person for the admin list: role ADMIN or EDITOR, whether owner, how many passkeys, whether password + code is set up, whether connected with the login (OIDC, ticket #33), when a passkey
 * was last used; areas = the pages at the top of the person's areas (none: the whole website; one that is deleted still counts); {@code me} = the one asking;
 * mail = their own address for the mails of the review (null: none), reviewer = may review (ticket #8; admins may anyway);
 * eventCategories = the categories of dates they look after (ticket #32; none: all dates; as with the areas); inviteUntil = until when their open invitation is
 * valid (ticket #3; null: none open — used, expired or withdrawn).
 */
public record UserDto(UUID id, String name, Role role, boolean owner, int passkeys, boolean password, boolean oidc, Instant lastUsedAt, boolean me,
                      Set<UUID> areas, String mail, boolean reviewer, Set<UUID> eventCategories,
                      Instant inviteUntil) {
}
