package de.cayu.cms.core.form.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
public record WebhookAuth(String kind, String headerName, String username, String secret) {

    // its own mapper on purpose: a record, no bean — nothing can be injected; it only writes and reads this record, sealed
    private static final ObjectMapper JSON = new ObjectMapper();
    /** The way to sign in at the target is not complete or not known. */
    private static final String INVALID = "form.authInvalid";
    /** Kinds of signing in: a token ("Bearer …") or a header of its own (name and value). */
    private static final String TOKEN = "token";
    private static final String HEADER_KIND = "header";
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
        } catch (final JsonProcessingException exception) {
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
        if (given == null || given.kind() == null || "none".equals(given.kind())) {
            return null;
        }
        final String kind = given.kind();
        final boolean keep = given.secret() == null || given.secret().isEmpty();
        final String secret = keep && sameServer && saved != null && kind.equals(saved.kind()) ? saved.secret() : given.secret();
        if (secret == null || secret.isBlank()) {
            throw ApiErrors.badRequest("form.authSecretMissing");
        }
        if (!ONE_LINE.matcher(secret).matches()) {
            throw ApiErrors.badRequest(INVALID);
        }
        return switch (kind) {
            case TOKEN -> new WebhookAuth(kind, null, null, secret.strip());
            case HEADER_KIND -> {
                final String header = given.headerName() == null ? "" : given.headerName().strip();
                if (!HEADER.matcher(header).matches() || TAKEN.contains(header.toLowerCase(Locale.ROOT))) {
                    throw ApiErrors.badRequest("form.authHeaderInvalid");
                }
                yield new WebhookAuth(kind, header, null, secret.strip());
            }
            case "basic" -> {
                final String user = given.username() == null ? "" : given.username().strip();
                if (user.isEmpty() || user.contains(":") || !ONE_LINE.matcher(user).matches()) {
                    throw ApiErrors.badRequest("form.authUserInvalid");
                }
                yield new WebhookAuth(kind, null, user, secret);
            }
            default -> throw ApiErrors.badRequest(INVALID);
        };
    }

    public String sealed(final SecretBox secretBox) {
        try {
            final String json = JSON.writeValueAsString(this);
            return secretBox.seal(json);
        } catch (final JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The header that signs in. */
    public Map<String, String> header() {
        return switch (this.kind) {
            case TOKEN -> Map.of(AUTHORIZATION, "Bearer " + this.secret);
            case HEADER_KIND -> Map.of(this.headerName, this.secret);
            default -> {
                final byte[] credentials = (this.username + ":" + this.secret).getBytes(StandardCharsets.UTF_8);
                yield Map.of(AUTHORIZATION, "Basic " + Base64.getEncoder().encodeToString(credentials));
            }
        };
    }

    /** For the admin — never the secret itself. */
    public static WebhookAuthDto toDto(final WebhookAuth auth) {
        if (auth == null) {
            return WebhookAuthDto.NONE;
        }
        return new WebhookAuthDto(auth.kind(), auth.headerName(), auth.username(), null, true);
    }

    /** Never the secret in a log line or an error. */
    @Override
    public String toString() {
        return "WebhookAuth[" + this.kind + "]";
    }
}
