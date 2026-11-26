package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.auth.control.Totp;
import de.cayu.cms.core.common.TextRules;

/**
 * Setting up password + code with an invitation: login name (no spaces, any case), password (at least 12 characters, no other rules — length
 * is what counts), the secret the app was given and its current code (proves the app is set up).
 */
public record PasswordSetupDto(@NotBlank @Size(min = 3, max = 50) @Pattern(regexp = TextRules.NO_SPACE) String loginName,
                               @NotNull @Size(min = 12, max = 200) String password,
                               @NotBlank @Size(min = Totp.SECRET_CHARS, max = 64) String secret,
                               @NotBlank @Size(max = 20) String code) {
}
