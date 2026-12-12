package de.cayu.cms.core.form.control;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.form.boundary.WebhookAuthDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** How a webhook signs in: what is refused, and that the secret never shows where it does not belong. */
class WebhookAuthTest {

    private static final String SECRET = "geheim-123";

    @Test
    void withoutSigningInNothingIsKept() {
        assertThat(WebhookAuth.of(new WebhookAuthDto("none", null, null, SECRET, false), null, true)).isNull();
        assertThat(WebhookAuth.of(null, null, true)).isNull();
    }

    @Test
    void aUserNameWithAColonWouldEndInThePassword() {
        // Basic sends "user:password": a ":" in the name would move the rest into the password
        assertThat(refusal(new WebhookAuthDto("basic", null, "anna:x", SECRET, false))).isEqualTo("form.authUserInvalid");
        assertThat(refusal(new WebhookAuthDto("basic", null, " ", SECRET, false))).isEqualTo("form.authUserInvalid");
    }

    @Test
    void anUnknownKindIsRefusedEvenPastTheForm() {
        assertThat(refusal(new WebhookAuthDto("oauth", null, null, SECRET, false))).isEqualTo("form.authInvalid");
    }

    @Test
    void theSecretIsNeverInALogLine() {
        final WebhookAuth auth = WebhookAuth.of(new WebhookAuthDto("token", null, null, SECRET, false), null, true);
        assertThat(auth.toString()).doesNotContain(SECRET).contains("TOKEN");
    }

    private static String refusal(final WebhookAuthDto given) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> WebhookAuth.of(given, null, true));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }
}
