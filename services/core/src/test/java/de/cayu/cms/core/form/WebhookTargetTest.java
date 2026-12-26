package de.cayu.cms.core.form;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.AddressProblem;
import de.cayu.cms.core.form.control.WebhookSender;
import de.cayu.cms.core.form.control.WebhookTarget;

import static org.assertj.core.api.Assertions.assertThat;

/** A form must not become a way into the server's own network — unless the installation allows it. */
class WebhookTargetTest {

    @Test
    void onlyHttpsToTheInternet() {
        assertThat(WebhookTarget.problem("https://93.184.215.14/hook", false)).isNull();
        assertThat(WebhookTarget.problem("http://93.184.215.14/hook", false)).isEqualTo(AddressProblem.HTTPS_NEEDED);
        assertThat(WebhookTarget.problem("ftp://93.184.215.14/hook", false)).isEqualTo(AddressProblem.INVALID);
        assertThat(WebhookTarget.problem("https://user:pw@93.184.215.14/hook", false)).isEqualTo(AddressProblem.INVALID);
        assertThat(WebhookTarget.problem("kein link", false)).isEqualTo(AddressProblem.INVALID);
    }

    @Test
    void theCheckedAddressIsWhereTheConnectionGoes() throws UnknownHostException {
        // the address the name led to is kept: connecting there, a second lookup cannot lead elsewhere (DNS rebinding)
        assertThat(WebhookTarget.check("https://93.184.215.14/hook", false).address()).isEqualTo(InetAddress.getByName("93.184.215.14"));
        // an installation that allows its own network connects by name
        assertThat(WebhookTarget.check("http://127.0.0.1:8080/hook", true).address()).isNull();
        // .invalid never resolves (RFC 6761)
        assertThat(WebhookTarget.problem("https://gibt-es-nicht.invalid/hook", false)).isEqualTo(AddressProblem.UNKNOWN_HOST);
    }

    @Test
    void logsAndMailsShowOnlyTheServerOfAnAddress() {
        // path and query often carry the receiver's secret
        assertThat(WebhookSender.serverOf("https://hooks.example.org:8443/abc/geheim?token=1")).isEqualTo("https://hooks.example.org:8443");
        assertThat(WebhookSender.serverOf("https://hooks.example.org/geheim")).isEqualTo("https://hooks.example.org");
        assertThat(WebhookSender.serverOf("kein link")).isEqualTo("?");
        assertThat(WebhookSender.serverOf("/nur/ein/pfad")).isEqualTo("?");
    }

    @Test
    void ownNetworkIsRefusedUnlessAllowed() {
        for (final String address : new String[] {"https://127.0.0.1/", "https://10.0.0.5/", "https://192.168.1.2/",
                "https://169.254.169.254/latest/meta-data/", "https://100.64.0.1/", "https://[::1]/", "https://[fd00::1]/"}) {
            assertThat(WebhookTarget.problem(address, false)).as(address).isEqualTo(AddressProblem.PRIVATE_NETWORK);
        }
        assertThat(WebhookTarget.problem("http://127.0.0.1:8080/hook", true)).isNull();
    }
}
