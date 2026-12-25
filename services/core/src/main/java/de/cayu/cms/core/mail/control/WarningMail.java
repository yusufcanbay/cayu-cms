package de.cayu.cms.core.mail.control;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Mails the people responsible for the website (WarningSettings) — the one way for warnings of the server, versions and changes of the admins.
 * The answer says whether a mail went out: without an address none does, and whoever keeps in mind what was mailed must not count it.
 */
@ApplicationScoped
public class WarningMail {

    @Inject
    WarningSettings warningSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MailSender mailSender;

    /** The server checks every 15 minutes: the missing address is logged once, not 96 times a day. */
    private final AtomicBoolean missingAddressLogged = new AtomicBoolean();

    /** {@code written}: the mail for the address, in the language of the website. True once it is sent, false when there is no address; a failure goes on. */
    public Uni<Boolean> send(final BiFunction<String, SiteSettingsDto, Mail> written) {
        final Uni<String> recipient = this.warningSettings.recipient();
        return recipient.flatMap(to -> {
            if (to == null) {
                this.logMissingAddress();
                return Uni.createFrom().item(false);
            }
            this.missingAddressLogged.set(false);
            return this.sendTo(to, written);
        });
    }

    private Uni<Boolean> sendTo(final String to, final BiFunction<String, SiteSettingsDto, Mail> written) {
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(settings -> {
            final Mail mail = written.apply(to, settings);
            return this.mailSender.send(mail);
        }).replaceWith(true);
    }

    private void logMissingAddress() {
        if (this.missingAddressLogged.compareAndSet(false, true)) {
            Log.warnf("warnings are not mailed: no address (Settings → Mail, or a mail address in the main address of the website)");
        }
    }
}
