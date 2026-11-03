package de.cayu.cms.core.mail.control;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.SSLException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.mail.LoginOption;
import io.vertx.ext.mail.MailConfig;
import io.vertx.ext.mail.MailMessage;
import io.vertx.ext.mail.StartTLSOptions;
import io.vertx.mutiny.core.Vertx;
import io.vertx.mutiny.ext.mail.MailClient;

/**
 * Sends the mails of the forms: over the mail server set in the admin — a client per mail, so a change applies at once
 * — or, without one, over the installation's (the Quarkus mailer). In test mode (CAYU_MAIL_MOCK) always only into the
 * log, whatever is set.
 */
@ApplicationScoped
public class MailSender {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(30);

    @Inject
    ReactiveMailer mailer;

    @Inject
    MailSettingsService mailSettingsService;

    @Inject
    Vertx vertx;

    /** Why a mail did not go out, in words people can act on (the key of the message in the admin). */
    public enum Failure {
        AUTH_FAILED("mail.authFailed"),
        UNREACHABLE("mail.unreachable"),
        TLS("mail.tls"),
        REJECTED("mail.rejected"),
        /** The server hung up — some (e.g. Mailtrap) do so instead of answering "wrong password". */
        CLOSED("mail.closed"),
        FAILED("mail.failed");

        private final String code;

        Failure(final String code) {
            this.code = code;
        }

        public String code() {
            return this.code;
        }
    }

    public Uni<Void> send(final Mail mail) {
        if (this.mailSettingsService.isTestMode()) {
            return this.mailer.send(mail);
        }
        final Uni<Optional<MailSettingsService.Server>> stored = this.mailSettingsService.stored();
        return stored.flatMap(server -> server.isPresent() ? this.sendOver(server.get(), mail) : this.mailer.send(mail));
    }

    /**
     * A test mail over the server as typed in the admin (before it is saved) — without a new password over the stored
     * one. In test mode only into the log.
     */
    public Uni<Void> test(final MailSettingsService.Server server, final Mail mail) {
        if (this.mailSettingsService.isTestMode()) {
            return this.mailer.send(mail);
        }
        return this.sendOver(server, mail);
    }

    /** Which failure an exception of sending stands for. */
    public static Failure failureOf(final Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            final String text = String.valueOf(cause.getMessage()).toLowerCase(Locale.ROOT);
            if (cause instanceof SSLException || text.contains("ssl") || text.contains("handshake") || text.contains("starttls")) {
                return Failure.TLS;
            }
            if (text.contains("535") || text.contains("534") || text.contains("authentication") || text.contains("auth failed")) {
                return Failure.AUTH_FAILED;
            }
            if (cause instanceof ConnectException || cause instanceof UnknownHostException || cause instanceof TimeoutException
                    || text.contains("connection refused") || text.contains("failed to resolve") || text.contains("timed out")) {
                return Failure.UNREACHABLE;
            }
            if (text.contains("550") || text.contains("553") || text.contains("554") || text.contains("sender")) {
                return Failure.REJECTED;
            }
            if (text.contains("socket was closed") || text.contains("connection closed") || text.contains("connection reset")) {
                return Failure.CLOSED;
            }
        }
        return Failure.FAILED;
    }

    private Uni<Void> sendOver(final MailSettingsService.Server server, final Mail mail) {
        final MailClient client = MailClient.create(this.vertx, this.config(server));
        final MailMessage message = new MailMessage()
                .setFrom(server.from())
                .setTo(mail.getTo())
                .setSubject(mail.getSubject())
                .setText(mail.getText());
        if (mail.getReplyTo() != null && !mail.getReplyTo().isBlank()) {
            message.addHeader("Reply-To", mail.getReplyTo());
        }
        return client.sendMail(message)
                .ifNoItem().after(SEND_TIMEOUT).failWith(TimeoutException::new)
                .replaceWithVoid()
                .eventually(client::close)
                .onFailure().invoke(error -> Log.debugf("mail over %s:%s failed: %s", server.host(), server.port(), error.toString()));
    }

    private MailConfig config(final MailSettingsService.Server server) {
        final boolean tls = "tls".equals(server.security());
        final boolean login = server.username() != null;
        final MailConfig config = new MailConfig()
                .setHostname(server.host())
                .setPort(server.port())
                .setSsl(tls)
                .setStarttls(tls ? StartTLSOptions.DISABLED : StartTLSOptions.REQUIRED)
                .setLogin(login ? LoginOption.REQUIRED : LoginOption.DISABLED)
                .setUsername(server.username())
                .setPassword(server.password());
        config.setConnectTimeout(CONNECT_TIMEOUT_MS);
        // the certificate must belong to the server's name — never "trust all"
        config.setHostnameVerificationAlgorithm("HTTPS");
        return config;
    }
}
