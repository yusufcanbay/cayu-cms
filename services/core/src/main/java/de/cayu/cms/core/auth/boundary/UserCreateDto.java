package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.auth.entity.Role;

public record UserCreateDto(@NotBlank @Size(max = UserCreateDto.MAX_NAME) String name, @NotNull Role role) {

    /** Longest name of a person who signs in (characters). */
    public static final int MAX_NAME = 100;
}
