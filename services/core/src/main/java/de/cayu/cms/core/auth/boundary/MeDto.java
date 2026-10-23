package de.cayu.cms.core.auth.boundary;

import java.util.UUID;

/** The signed-in person; {@code id} is null for the admin token. */
public record MeDto(UUID id, String name, String role) {
}
