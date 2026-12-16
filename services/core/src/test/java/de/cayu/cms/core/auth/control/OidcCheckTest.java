package de.cayu.cms.core.auth.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OidcCheckTest {

    @Test
    void problemsOfAWebhookAddressAreSaidForALogin() {
        assertThat(OidcCheck.asOidcProblem(null)).isNull();
        assertThat(OidcCheck.asOidcProblem("form.webhookPrivate")).isEqualTo("oidc.private");
        assertThat(OidcCheck.asOidcProblem("form.webhookUnknownHost")).isEqualTo("oidc.unknownHost");
        assertThat(OidcCheck.asOidcProblem("form.webhookInvalid")).isEqualTo("oidc.invalidAddress");
        assertThat(OidcCheck.asOidcProblem("form.webhookHttps")).isEqualTo("oidc.invalidAddress");
    }
}
