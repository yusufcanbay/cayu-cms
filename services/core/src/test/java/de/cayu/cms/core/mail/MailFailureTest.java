package de.cayu.cms.core.mail;

import java.net.ConnectException;
import java.net.UnknownHostException;

import javax.net.ssl.SSLHandshakeException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.mail.control.MailSender.Failure;

import static org.assertj.core.api.Assertions.assertThat;

class MailFailureTest {

    @Test
    void failuresOfSendingAreSaidInWordsPeopleCanActOn() {
        assertThat(MailSender.failureOf(new IllegalStateException("535 5.7.8 Username and Password not accepted"))).isEqualTo(Failure.AUTH_FAILED);
        assertThat(MailSender.failureOf(new RuntimeException("wrapped", new ConnectException("Connection refused")))).isEqualTo(Failure.UNREACHABLE);
        assertThat(MailSender.failureOf(new UnknownHostException("smtp.example.invalid"))).isEqualTo(Failure.UNREACHABLE);
        assertThat(MailSender.failureOf(new SSLHandshakeException("PKIX path building failed"))).isEqualTo(Failure.TLS);
        assertThat(MailSender.failureOf(new IllegalStateException("553 5.7.1 Sender address rejected"))).isEqualTo(Failure.REJECTED);
        // Mailtrap hangs up on a wrong password instead of answering 535
        assertThat(MailSender.failureOf(new IllegalStateException("socket was closed unexpected."))).isEqualTo(Failure.CLOSED);
        assertThat(MailSender.failureOf(new IllegalStateException("something else"))).isEqualTo(Failure.FAILED);
    }
}
