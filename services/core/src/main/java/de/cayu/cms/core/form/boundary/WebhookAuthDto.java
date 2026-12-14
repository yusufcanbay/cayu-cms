package de.cayu.cms.core.form.boundary;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * How CaYu signs in at a webhook: {@code none}, {@code token} ({@code Authorization: Bearer …}), {@code header} (an own
 * header, e.g. {@code X-API-Key}) or {@code basic} (user and password). {@code secret} (token, key or password) only goes
 * in — empty keeps the one saved; it never comes back, {@code secretSet} says whether there is one.
 */
public record WebhookAuthDto(
        @Pattern(regexp = "^(none|token|header|basic)$") String kind,
        @Size(max = 60) String headerName,
        @Size(max = 200) String username,
        @Size(max = 2000) String secret,
        Boolean secretSet
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public WebhookAuthDto {
        secretSet = Boolean.TRUE.equals(secretSet);
    }


    public static final WebhookAuthDto NONE = new WebhookAuthDto("none", null, null, null, false);
}
