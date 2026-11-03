package de.cayu.cms.core.form;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.form.control.WebhookTarget;

import static org.assertj.core.api.Assertions.assertThat;

/** A form must not become a way into the server's own network — unless the installation allows it. */
class WebhookTargetTest {

    @Test
    void onlyHttpsToTheInternet() {
        assertThat(WebhookTarget.problem("https://93.184.215.14/hook", false)).isNull();
        assertThat(WebhookTarget.problem("http://93.184.215.14/hook", false)).isEqualTo("form.webhookHttps");
        assertThat(WebhookTarget.problem("ftp://93.184.215.14/hook", false)).isEqualTo("form.webhookInvalid");
        assertThat(WebhookTarget.problem("https://user:pw@93.184.215.14/hook", false)).isEqualTo("form.webhookInvalid");
        assertThat(WebhookTarget.problem("kein link", false)).isEqualTo("form.webhookInvalid");
    }

    @Test
    void ownNetworkIsRefusedUnlessAllowed() {
        for (final String address : new String[] {"https://127.0.0.1/", "https://10.0.0.5/", "https://192.168.1.2/",
                "https://169.254.169.254/latest/meta-data/", "https://100.64.0.1/", "https://[::1]/", "https://[fd00::1]/"}) {
            assertThat(WebhookTarget.problem(address, false)).as(address).isEqualTo("form.webhookPrivate");
        }
        assertThat(WebhookTarget.problem("http://127.0.0.1:8080/hook", true)).isNull();
    }
}
