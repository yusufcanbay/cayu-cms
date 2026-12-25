package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * The OIDC provider of the installation. {@code issuer}: its address (https, as in its discovery document), {@code name}: what the sign-in button
 * says ("Mit <name> anmelden"). {@code secret} is only sent, never returned: null keeps the stored one, "" removes it; {@code hasSecret} says
 * whether one is there. Read only: {@code source} ({@code admin} = set here, {@code installation} = CAYU_OIDC_*, cannot be changed here, {@code none}
 * = not set up) and {@code redirectUri}, the address to enter at the provider.
 */
public record OidcSettingsDto(
        // https, then a host and an optional path, no spaces — "https://login.example.org/realms/schule" ✓, "http://login.example.org" ✗
        @NotNull @Size(max = OidcSettingsDto.MAX_IDENTIFIER) @Pattern(regexp = "^https://[^\\s/?#]+(/[^\\s?#]*)?$") String issuer,
        @NotNull @Size(min = 1, max = OidcSettingsDto.MAX_IDENTIFIER) @Pattern(regexp = TextRules.NO_SPACE) String clientId,
        @Size(max = SecretBox.MAX_SECRET) String secret,
        @NotNull @Size(min = 1, max = OidcSettingsDto.MAX_NAME) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String name,
        Boolean hasSecret,
        String source,
        String redirectUri
) {

    /** Left out of a request: false — Jackson 3 refuses a missing primitive, so this is a wrapper, never null after this. */
    public OidcSettingsDto {
        hasSecret = Boolean.TRUE.equals(hasSecret);
    }

    /** Longest issuer and client id (characters) — as long as the issuer of a login may be in the database. */
    public static final int MAX_IDENTIFIER = 255;

    /** Longest name of the provider (characters) — it stands on the sign-in button. */
    public static final int MAX_NAME = 60;
}
