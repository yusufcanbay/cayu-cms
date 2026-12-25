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
public record PasswordSetupDto(@NotBlank @Size(min = PasswordSetupDto.MIN_LOGIN_NAME, max = PasswordSetupDto.MAX_LOGIN_NAME)
                               @Pattern(regexp = TextRules.NO_SPACE) String loginName,
                               @NotNull @Size(min = PasswordSetupDto.MIN_PASSWORD, max = PasswordSetupDto.MAX_PASSWORD) String password,
                               @NotBlank @Size(min = Totp.SECRET_CHARS, max = PasswordSetupDto.MAX_TOTP_SECRET) String secret,
                               @NotBlank @Size(max = CodeDto.MAX_CODE) String code) {

    /** Shortest login name (characters). */
    public static final int MIN_LOGIN_NAME = 3;

    /** Longest login name (characters). */
    public static final int MAX_LOGIN_NAME = 50;

    /** Shortest password (characters) — length is what counts, so there are no other rules. */
    public static final int MIN_PASSWORD = 12;

    /** Longest password (characters): room for a password manager or a sentence, but no huge text to hash. */
    public static final int MAX_PASSWORD = 200;

    /** Longest secret of the app codes (Base32 characters). */
    public static final int MAX_TOTP_SECRET = 64;
}
