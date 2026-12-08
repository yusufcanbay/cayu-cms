package de.cayu.cms.core.auth.control;

import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.auth.entity.AppUser;
import de.cayu.cms.core.health.control.WarningSettings;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Tells the warning address when the admins change — someone who got into the admin would first make themselves a way in that stays. Sent after
 * the change is saved; a mail that fails is logged and does not undo the change.
 */
@ApplicationScoped
public class AdminChangeMail {

    private static final String LINE = "\n";

    @Inject
    AppUserRepository appUserRepository;

    @Inject
    WarningSettings warningSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    /** Mails the change, if there is one; {@code by} is null for a change from the server or with the admin token. */
    public Uni<Void> send(final Optional<AdminChange> change, final UUID by) {
        if (change.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<String> byName = this.nameOf(by);
        return byName.flatMap(who -> this.warningSettings.recipient().flatMap(to -> this.mailTo(to, change.get(), who)))
                .onFailure().recoverWithUni(error -> {
                    // the change is saved; only the mail about it is missing
                    Log.warnf("admin change not mailed (%s)", MailSender.failureOf(error));
                    return Uni.createFrom().voidItem();
                });
    }

    /** The name of the person who changed it, null when nobody signed in did. */
    @WithSession
    Uni<String> nameOf(final UUID by) {
        if (by == null) {
            return Uni.createFrom().nullItem();
        }
        final Uni<AppUser> user = this.appUserRepository.findById(by);
        return user.map(found -> found == null ? null : found.getName());
    }

    private Uni<Void> mailTo(final String to, final AdminChange change, final String by) {
        if (to == null) {
            Log.warnf("admin change not mailed: no address (Settings → Mail, or a mail address in the main address of the website)");
            return Uni.createFrom().voidItem();
        }
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(settings -> {
            final Mail mail = this.mail(to, change, by, settings);
            return this.mailSender.send(mail);
        }).invoke(() -> Log.infof("admin change mailed: %s", change.kind()));
    }

    private Mail mail(final String to, final AdminChange change, final String by, final SiteSettingsDto site) {
        final SiteMessages texts = SiteTexts.messages(site.defaultLanguage());
        final String what = switch (change.kind()) {
            case BECAME_ADMIN -> texts.adminChangeBecameAdmin(change.name(), site.name());
            case NO_LONGER_ADMIN -> texts.adminChangeNoLongerAdmin(change.name(), site.name());
            case REMOVED -> texts.adminChangeRemoved(change.name(), site.name());
            case NEW_DEVICE -> texts.adminChangeNewDevice(change.name(), site.name());
            case OWNER -> texts.adminChangeOwner(change.name(), site.name());
        };
        final String who;
        if (by == null) {
            who = texts.adminChangeByServer();
        } else {
            who = texts.adminChangeBy(by);
        }
        final String text = what + LINE + who + LINE + LINE + texts.adminChangeFooter(this.siteConfig.baseUrl() + "/admin/users") + LINE;
        return Mail.withText(to, texts.adminChangeSubject(site.name()), text);
    }
}
