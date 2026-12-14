package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * How CaYu signs in at a webhook — many endpoints take nothing without it: a token ({@code Authorization: Bearer …}), an
 * API key in a header of their choice, or user and password ({@code Authorization: Basic …}). Kept sealed as JSON like
 * the mail password; the secret is never shown again, never logged and never exported. The signature of every sending
 * stays as well.
 */
public record WebhookAuth(Kind kind, String headerName, String username, String secret) {

    /** The ways to sign in — as the admin sends them and as they are kept sealed: small letters ("token"). */
    public enum Kind {
        NONE,
        /** {@code Authorization: Bearer …} */
        TOKEN,
        /** A header of its own: name and value. */
        HEADER,
        /** User and password: {@code Authorization: Basic …} */
        BASIC;

        @JsonCreator
        public static Kind of(final String value) {
            return Kind.valueOf(value.toUpperCase(Locale.ROOT));
        }

        @JsonValue
        public String json() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    // its own mapper on purpose: a record, no bean — nothing can be injected; it only writes and reads this record, sealed
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** The way to sign in at the target is not complete or not known. */
    private static final String INVALID = "form.authInvalid";
    /** The header for "Bearer …" and "Basic …". */
    private static final String AUTHORIZATION = "Authorization";
    /** Name of an HTTP header: 1 to 60 letters, digits or "-". "X-API-Key" ✓, "X API Key" ✗, "X-Key:" ✗. */
    private static final Pattern HEADER = Pattern.compile("^[A-Za-z0-9-]{1,60}$");
    /**
     * No line break and no NUL byte anywhere — a value must never make a header of its own. "geheim123" ✓,
     * "geheim⏎X-Admin: 1" ✗.
     */
    private static final Pattern ONE_LINE = Pattern.compile("^[^\\r\\n\\x00]*$");
    /** Headers CaYu sets itself or the connection needs. */
    private static final Set<String> TAKEN = Set.of("host", "content-type", "content-length", "transfer-encoding", "connection",
            "user-agent", "cookie", "x-cayu-delivery", "x-cayu-timestamp", "x-cayu-signature");

    /** What is saved for a webhook — null without sign-in, or when the key to open it is gone. */
    public static WebhookAuth opened(final SecretBox secretBox, final String sealed) {
        final String json = secretBox.open(sealed);
        if (json == null) {
            return null;
        }
        try {
            return JSON.readValue(json, WebhookAuth.class);
        } catch (final JacksonException exception) {
            // opened, but not readable: the stored value is damaged — the webhook then goes without signing in, the target will refuse it
            // only the kind of error: its message may quote the value, and that holds the secret
            Log.warnf("the sign-in of a webhook could not be read (%s)", exception.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * The sign-in as given, checked — the secret left empty keeps the saved one (same kind, same server). Null: none.
     * {@code sameServer}: the address still leads to the server the secret was given for — else it must be typed again,
     * so a changed address never takes a saved secret somewhere else.
     */
    public static WebhookAuth of(final WebhookAuthDto given, final WebhookAuth saved, final boolean sameServer) {
        if (given == null || given.kind() == null) {
            return null;
        }
        final Kind kind = kind(given.kind());
        if (kind == Kind.NONE) {
            return null;
        }
        final boolean keep = given.secret() == null || given.secret().isEmpty();
        final String secret;
        if (keep && sameServer && saved != null && kind == saved.kind()) {
            secret = saved.secret();
        } else {
            secret = given.secret();
        }
        if (secret == null || secret.isBlank()) {
            throw ApiErrors.badRequest("form.authSecretMissing");
        }
        if (!ONE_LINE.matcher(secret).matches()) {
            throw ApiErrors.badRequest(INVALID);
        }
        return switch (kind) {
            case TOKEN -> new WebhookAuth(kind, null, null, secret.strip());
            case HEADER -> {
                final String header = given.headerName() == null ? "" : given.headerName().strip();
                if (!HEADER.matcher(header).matches() || TAKEN.contains(header.toLowerCase(Locale.ROOT))) {
                    throw ApiErrors.badRequest("form.authHeaderInvalid");
                }
                yield new WebhookAuth(kind, header, null, secret.strip());
            }
            case BASIC -> {
                final String user = given.username() == null ? "" : given.username().strip();
                if (user.isEmpty() || user.contains(":") || !ONE_LINE.matcher(user).matches()) {
                    throw ApiErrors.badRequest("form.authUserInvalid");
                }
                yield new WebhookAuth(kind, null, user, secret);
            }
            // returned above: without signing in there is nothing to check
            case NONE -> null;
        };
    }

    private static Kind kind(final String given) {
        try {
            return Kind.of(given);
        } catch (final IllegalArgumentException _) {
            // the DTO lets only the four through — this guards every other way in
            throw ApiErrors.badRequest(INVALID);
        }
    }

    public String sealed(final SecretBox secretBox) {
        try {
            final String json = JSON.writeValueAsString(this);
            return secretBox.seal(json);
        } catch (final JacksonException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The header that signs in. */
    public Map<String, String> header() {
        return switch (this.kind) {
            case TOKEN -> Map.of(AUTHORIZATION, "Bearer " + this.secret);
            case HEADER -> Map.of(this.headerName, this.secret);
            case BASIC -> {
                final byte[] credentials = (this.username + ":" + this.secret).getBytes(StandardCharsets.UTF_8);
                yield Map.of(AUTHORIZATION, "Basic " + Base64.getEncoder().encodeToString(credentials));
            }
            // never kept: of() gives null for it
            case NONE -> Map.of();
        };
    }

    /** For the admin — never the secret itself. */
    public static WebhookAuthDto toDto(final WebhookAuth auth) {
        if (auth == null) {
            return WebhookAuthDto.NONE;
        }
        return new WebhookAuthDto(auth.kind().json(), auth.headerName(), auth.username(), null, true);
    }

    /** Never the secret in a log line or an error. */
    @Override
    public String toString() {
        return "WebhookAuth[" + this.kind + "]";
    }
}
