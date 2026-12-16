package de.cayu.cms.core.event.control;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.CalendarEvents;
import de.cayu.cms.core.publish.control.RegistrationMessages;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * The two mails of a registration (ticket #31), plain text in the view it was made in: the link to confirm, then "you are signed up" with the link to
 * sign off. Both links carry the same secret; they lead to a page with a button, so a mail program opening links by itself changes nothing.
 */
@ApplicationScoped
public class RegistrationMail {

    /** Where the links of the mails lead (PublicRegistrationResource). */
    public static final String CONFIRM_PATH = "/api/registration/confirm/";
    public static final String CANCEL_PATH = "/api/registration/cancel/";
    /** More days than this are written as first – last: a weekly course over a year would fill the mail. */
    private static final int MAX_LISTED_DAYS = 8;
    private static final String DASH = " – ";
    /** The registrations in the admin (RegistrationsPage). */
    private static final String ADMIN_LIST = "/admin/registrations";

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    @Inject
    RegistrationSettings registrationSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    /** The first mail: please confirm. Fails if it cannot be sent — then the registration is not kept. */
    Uni<Void> askToConfirm(final EventRegistration registration, final Event event, final String token, final List<LocalDate> days, final String siteName) {
        final RegistrationMessages texts = SiteTexts.registration(Languages.base(registration.getLanguage()));
        final String title = title(event, registration.getLanguage());
        final String body = texts.mailConfirmText(title, this.when(event, days, registration.getLanguage()), this.link(CONFIRM_PATH, token));
        final Mail mail = Mail.withText(registration.getEmail(), texts.mailConfirmSubject(title), withFooter(body, texts, siteName));
        return this.mailSender.send(mail)
                .invoke(() -> Log.infof("registration %s for event %s: mail to confirm sent", registration.getId(), event.getId()));
    }

    /** The second mail: signed up, with the link to sign off. Not sent: the registration holds all the same — only logged. */
    Uni<Void> confirmed(final EventRegistration registration, final Event event, final String token, final List<LocalDate> days, final String siteName) {
        final RegistrationMessages texts = SiteTexts.registration(Languages.base(registration.getLanguage()));
        final String title = title(event, registration.getLanguage());
        final String body = texts.mailConfirmedText(registration.getName(), title, this.when(event, days, registration.getLanguage()),
                String.valueOf(registration.getPersons()), this.link(CANCEL_PATH, token));
        final Mail mail = Mail.withText(registration.getEmail(), texts.mailConfirmedSubject(title), withFooter(body, texts, siteName));
        return this.mailSender.send(mail)
                .invoke(() -> Log.infof("registration %s for event %s: confirmation sent", registration.getId(), event.getId()))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("registration %s: confirmation not mailed (%s)", registration.getId(), MailSender.failureOf(failure));
                    return null;
                });
    }

    /** Confirmed while all places are taken (ticket #42): on the waiting list, its place, the link to sign off. Not sent: it waits all the same — only logged. */
    Uni<Void> waiting(final EventRegistration registration, final Event event, final String token, final List<LocalDate> days, final int place,
                      final String siteName) {
        final RegistrationMessages texts = SiteTexts.registration(Languages.base(registration.getLanguage()));
        final String title = title(event, registration.getLanguage());
        final String body = texts.mailWaitingText(registration.getName(), title, this.when(event, days, registration.getLanguage()),
                String.valueOf(registration.getPersons()), String.valueOf(place), this.link(CANCEL_PATH, token));
        final Mail mail = Mail.withText(registration.getEmail(), texts.mailWaitingSubject(title), withFooter(body, texts, siteName));
        return this.mailSender.send(mail)
                .invoke(() -> Log.infof("registration %s for event %s: waiting list mail sent", registration.getId(), event.getId()))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("registration %s: waiting list mail not sent (%s)", registration.getId(), MailSender.failureOf(failure));
                    return null;
                });
    }

    /** Moved up from the waiting list (ticket #42): signed up now, with a new link to sign off. Not sent: the place is theirs all the same — only logged. */
    Uni<Void> movedUp(final EventRegistration registration, final Event event, final String token, final List<LocalDate> days) {
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(loaded -> {
            final RegistrationMessages texts = SiteTexts.registration(Languages.base(registration.getLanguage()));
            final String title = title(event, registration.getLanguage());
            final String body = texts.mailMovedUpText(registration.getName(), title, this.when(event, days, registration.getLanguage()),
                    String.valueOf(registration.getPersons()), this.link(CANCEL_PATH, token));
            final Mail mail = Mail.withText(registration.getEmail(), texts.mailConfirmedSubject(title), withFooter(body, texts, loaded.name()));
            return this.mailSender.send(mail);
        })
                .invoke(() -> Log.infof("registration %s for event %s: moved up, mail sent", registration.getId(), event.getId()))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("registration %s: mail after moving up not sent (%s)", registration.getId(), MailSender.failureOf(failure));
                    return null;
                });
    }

    /**
     * To the people running the website, when the setting names an address: a registration is confirmed — the date and how many, no name and no address
     * of the person (they are in the admin). Not sent: the registration holds all the same — only logged.
     */
    Uni<Void> notifyNew(final EventRegistration registration, final Event event, final List<LocalDate> days) {
        final Uni<RegistrationSettingsDto> settings = this.registrationSettings.get();
        return settings.flatMap(found -> {
            if (found.notifyEmail() == null) {
                return Uni.createFrom().voidItem();
            }
            final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
            return site.flatMap(loaded -> this.sendNotice(found.notifyEmail(), registration, event, days, loaded));
        }).onFailure().recoverWithItem(failure -> {
            Log.warnf("registration %s: notice to the website not mailed (%s)", registration.getId(), MailSender.failureOf(failure));
            return null;
        });
    }

    private Uni<Void> sendNotice(final String to, final EventRegistration registration, final Event event, final List<LocalDate> days,
                                 final SiteSettingsDto site) {
        final String language = site.defaultLanguage();
        final RegistrationMessages texts = SiteTexts.registration(Languages.base(language));
        final String title = title(event, language);
        final String body = texts.notifyText(title, this.when(event, days, language), String.valueOf(registration.getPersons()),
                this.siteConfig.baseUrl() + ADMIN_LIST);
        final Mail mail = Mail.withText(to, texts.notifySubject(title), withFooter(body, texts, site.name()));
        return this.mailSender.send(mail)
                .invoke(() -> Log.infof("registration %s for event %s: notice sent to the website", registration.getId(), event.getId()));
    }

    private String link(final String path, final String token) {
        return this.siteConfig.baseUrl() + path + token;
    }

    /** The title in the view of the registration, else in its language, else the first there is. */
    static String title(final Event event, final String view) {
        final String own = event.getTitles().get(view);
        if (own != null) {
            return own;
        }
        final String language = event.getTitles().get(Languages.base(view));
        if (language != null) {
            return language;
        }
        return event.getTitles().values().stream().sorted().findFirst().orElse("");
    }

    /** The days of the registration as the language writes them, with the time: each, or first – last when there are many or it lasts several days. */
    private String when(final Event event, final List<LocalDate> days, final String view) {
        final DateTimeFormatter written = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.forLanguageTag(Languages.base(view)));
        String text;
        if (event.getEndDate() != null) {
            text = written.format(event.getStartDate()) + DASH + written.format(event.getEndDate());
        } else if (days.size() > MAX_LISTED_DAYS) {
            text = written.format(days.getFirst()) + DASH + written.format(days.getLast());
        } else {
            text = days.stream().map(written::format).collect(Collectors.joining("; "));
        }
        final LocalTime from = event.getStartTime();
        if (from != null) {
            text += ", " + CalendarEvents.clock(from);
            if (event.getEndTime() != null) {
                text += "–" + CalendarEvents.clock(event.getEndTime());
            }
        }
        return text;
    }

    private static String withFooter(final String body, final RegistrationMessages texts, final String siteName) {
        return body + "\n\n—\n" + texts.mailFooter(siteName);
    }
}
