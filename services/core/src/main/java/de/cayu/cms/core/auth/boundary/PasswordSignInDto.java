package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Signing in with login name, password and the app code (or a recovery code). */
public record PasswordSignInDto(@NotBlank @Size(max = 50) String loginName, @NotNull @Size(max = 200) String password,
                                @NotBlank @Size(max = 20) String code) {
}
