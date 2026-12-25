package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Signing in with login name, password and the app code (or a recovery code). */
public record PasswordSignInDto(@NotBlank @Size(max = PasswordSetupDto.MAX_LOGIN_NAME) String loginName,
                                @NotNull @Size(max = PasswordSetupDto.MAX_PASSWORD) String password,
                                @NotBlank @Size(max = CodeDto.MAX_CODE) String code) {
}
