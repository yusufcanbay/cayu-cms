package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.auth.entity.Role;

public record UserCreateDto(@NotBlank @Size(max = 100) String name, @NotNull Role role) {
}
