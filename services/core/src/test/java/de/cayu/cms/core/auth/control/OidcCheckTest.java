package de.cayu.cms.core.auth.control;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.AddressProblem;

import static org.assertj.core.api.Assertions.assertThat;

class OidcCheckTest {

    @Test
    void problemsOfAWebhookAddressAreSaidForALogin() {
        assertThat(OidcCheck.addressProblem(AddressProblem.PRIVATE_NETWORK)).isEqualTo("oidc.private");
        assertThat(OidcCheck.addressProblem(AddressProblem.UNKNOWN_HOST)).isEqualTo("oidc.unknownHost");
        assertThat(OidcCheck.addressProblem(AddressProblem.INVALID)).isEqualTo("oidc.invalidAddress");
        assertThat(OidcCheck.addressProblem(AddressProblem.HTTPS_NEEDED)).isEqualTo("oidc.invalidAddress");
    }
}
