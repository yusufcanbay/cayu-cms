package de.cayu.cms.core.auth.boundary;

import io.vertx.core.json.DecodeException;
import io.vertx.core.json.JsonObject;

import de.cayu.cms.core.common.ApiErrors;

/** What the browser sends back from a passkey (a new one, signing in, confirming) — JSON, read for the WebAuthn check. */
final class PasskeyBody {

    private PasskeyBody() {
    }

    /** The body as JSON; not readable or none: refused with {@code code}, as if the passkey had said no. */
    static JsonObject parsed(final String body, final String code) {
        try {
            return new JsonObject(body);
        } catch (final DecodeException | NullPointerException _) {
            // not JSON or no body: the browser did not send a passkey answer
            throw ApiErrors.badRequest(code);
        }
    }
}
