package de.cayu.cms.core.auth.boundary;

import de.cayu.cms.core.auth.entity.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserCreateDto(@NotBlank @Size(max = 100) String name, @NotNull Role role) {
}
