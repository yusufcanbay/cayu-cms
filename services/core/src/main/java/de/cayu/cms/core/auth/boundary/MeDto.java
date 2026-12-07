package de.cayu.cms.core.auth.boundary;

import java.util.UUID;

/** The signed-in person; {@code id} is null for the admin token. role: ADMIN or EDITOR; owner: the one who set CaYu up (Role.OWNER). */
public record MeDto(UUID id, String name, String role, boolean owner) {
}
