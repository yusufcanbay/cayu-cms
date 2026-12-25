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
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.mail.control.WarningMail;
import de.cayu.cms.core.publish.control.MailMessages;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;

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
    WarningMail warningMail;

    @Inject
    SiteConfig siteConfig;

    /** Mails the change, if there is one; {@code by} is null for a change from the server or with the admin token. */
    public Uni<Void> send(final Optional<AdminChange> change, final UUID by) {
        if (change.isEmpty()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<String> byName = this.nameOf(by);
        return byName.flatMap(who -> this.warningMail.send((to, site) -> this.mail(to, change.get(), who, site)))
                .invoke(mailed -> Log.infof("admin change %s: %s", mailed ? "mailed" : "not mailed, no address", change.get().kind()))
                .replaceWithVoid()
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

    private Mail mail(final String to, final AdminChange change, final String by, final SiteSettingsDto site) {
        final MailMessages texts = SiteTexts.mail(site.defaultLanguage());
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
