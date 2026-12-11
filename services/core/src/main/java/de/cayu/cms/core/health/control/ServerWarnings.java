package de.cayu.cms.core.health.control;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.health.boundary.HealthDto;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.MailMessages;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;

/**
 * Warns by mail when something is wrong on the server — the people of a website rarely look at Settings → State of the server, and most have no
 * access to the server. Every 15 minutes on a server (ServerWatch.onServer): a mail when something new is wrong, when something is fine again,
 * and once a day while something is still wrong. Whether the website answers from outside counts only after two checks in a row (a restart of
 * Caddy is no problem). What was mailed is kept in memory: after a restart a problem still there is mailed once more.
 * <p>
 * What the server cannot tell: that it is off, or that core itself does not run — that needs a check from outside.
 */
@ApplicationScoped
public class ServerWarnings {

    /** While something is still wrong, it is mailed again after this long. */
    static final Duration REMIND_AFTER = Duration.ofHours(24);
    private static final String LINE = "\n";
    private static final String ITEM = "• ";

    @Inject
    HealthService healthService;

    @Inject
    ServerWatch serverWatch;

    @Inject
    WarningSettings warningSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    /** The parts that were down at the last mail; when it went out; whether the website did not answer from outside at the last check. */
    private Set<String> mailed = Set.of();
    private Instant mailedAt = Instant.MIN;
    private boolean outsideDownBefore;

    /** What the mail says: what is new, what is still wrong, what is fine again. */
    record Change(List<HealthDto.Part> fresh, List<HealthDto.Part> still, List<String> solved) {

        boolean clear() {
            return this.fresh.isEmpty() && this.still.isEmpty();
        }
    }

    @Scheduled(every = "15m", delayed = "2m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> check() {
        if (!this.serverWatch.onServer()) {
            return Uni.createFrom().voidItem();
        }
        final Uni<HealthDto> report = this.healthService.report();
        return report.flatMap(given -> this.warn(given, Instant.now()));
    }

    /** Compares the report with what was mailed, and mails what changed — or, once a day, what is still wrong. */
    Uni<Void> warn(final HealthDto report, final Instant now) {
        final List<HealthDto.Part> down = this.confirmed(report.parts());
        final Change change = this.change(down, now);
        if (change == null) {
            return Uni.createFrom().voidItem();
        }
        final Set<String> names = new LinkedHashSet<>(down.stream().map(HealthDto.Part::name).toList());
        final Uni<String> recipient = this.warningSettings.recipient();
        return recipient.flatMap(to -> this.mailTo(to, change))
                .invoke(() -> this.remember(names, now))
                .onFailure().recoverWithUni(error -> {
                    // kept as it was: the next check tries again
                    Log.warnf("warning mail not sent (%s)", MailSender.failureOf(error));
                    return Uni.createFrom().voidItem();
                });
    }

    /** The parts that are down — the website from outside (and its certificate with it) only when it did not answer the time before either. */
    private List<HealthDto.Part> confirmed(final List<HealthDto.Part> parts) {
        final String outside = HealthPart.OUTSIDE.key();
        final boolean outsideDown = parts.stream().anyMatch(part -> outside.equals(part.name()) && !part.up());
        final boolean counts = outsideDown && this.outsideDownBefore;
        this.outsideDownBefore = outsideDown;
        final List<HealthDto.Part> down = new ArrayList<>();
        for (final HealthDto.Part part : parts) {
            final boolean fromOutside = outsideDown && (outside.equals(part.name()) || HealthPart.CERTIFICATE.key().equals(part.name()));
            if (!part.up() && (counts || !fromOutside)) {
                down.add(part);
            }
        }
        return down;
    }

    /** A warning still standing is mailed again once {@link #REMIND_AFTER} has passed since the last mail — exactly then, not a moment earlier. */
    static boolean remindNow(final Instant mailedAt, final Instant now) {
        return !now.isBefore(mailedAt.plus(REMIND_AFTER));
    }

    /** What to mail now, null when nothing. */
    private Change change(final List<HealthDto.Part> down, final Instant now) {
        final List<HealthDto.Part> fresh = down.stream().filter(part -> !this.mailed.contains(part.name())).toList();
        final List<HealthDto.Part> still = down.stream().filter(part -> this.mailed.contains(part.name())).toList();
        final Set<String> names = new LinkedHashSet<>(down.stream().map(HealthDto.Part::name).toList());
        final List<String> solved = this.mailed.stream().filter(name -> !names.contains(name)).toList();
        final boolean remind = !still.isEmpty() && remindNow(this.mailedAt, now);
        if (fresh.isEmpty() && solved.isEmpty() && !remind) {
            return null;
        }
        return new Change(fresh, still, solved);
    }

    private void remember(final Set<String> names, final Instant now) {
        this.mailed = names;
        this.mailedAt = now;
    }

    private Uni<Void> mailTo(final String to, final Change change) {
        if (to == null) {
            Log.warnf("warning not mailed: no address (Settings → Mail, or a mail address in the main address of the website)");
            return Uni.createFrom().voidItem();
        }
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(settings -> {
            final Mail mail = this.mail(to, change, settings);
            return this.mailSender.send(mail);
        }).invoke(() -> Log.infof("warning mailed: new %s, still %s, solved %s", names(change.fresh()), names(change.still()), change.solved()));
    }

    private Mail mail(final String to, final Change change, final SiteSettingsDto site) {
        final MailMessages texts = SiteTexts.mail(site.defaultLanguage());
        final String subject;
        if (change.clear()) {
            subject = texts.warningClearSubject(site.name());
        } else if (!change.fresh().isEmpty()) {
            subject = texts.warningSubject(site.name());
        } else if (!change.solved().isEmpty()) {
            subject = texts.warningBetterSubject(site.name());
        } else {
            subject = texts.warningReminderSubject(site.name());
        }
        final StringBuilder text = new StringBuilder();
        if (change.clear()) {
            text.append(texts.warningClearText(site.name())).append(LINE);
        } else {
            text.append(texts.warningIntro(site.name())).append(LINE);
        }
        this.section(text, texts.warningNew(), change.fresh(), texts);
        this.section(text, texts.warningStill(), change.still(), texts);
        if (!change.solved().isEmpty()) {
            text.append(LINE).append(texts.warningSolved()).append(LINE);
            for (final String name : change.solved()) {
                text.append(ITEM).append(WarningTexts.part(texts, part(name))).append(LINE);
            }
        }
        text.append(LINE).append(texts.warningFooter(this.siteConfig.baseUrl() + "/admin/settings")).append(LINE);
        return Mail.withText(to, subject, text.toString());
    }

    private void section(final StringBuilder text, final String heading, final List<HealthDto.Part> parts, final MailMessages texts) {
        if (parts.isEmpty()) {
            return;
        }
        text.append(LINE).append(heading).append(LINE);
        for (final HealthDto.Part part : parts) {
            text.append(ITEM).append(WarningTexts.part(texts, part(part.name())));
            // every check that is down says why — should one not, its name alone still says where
            if (part.problem() != null) {
                text.append(": ").append(WarningTexts.problem(texts, HealthProblem.of(part.problem())));
            }
            text.append(LINE);
        }
    }

    private static HealthPart part(final String name) {
        return HealthPart.valueOf(name.toUpperCase(Locale.ROOT));
    }

    private static List<String> names(final List<HealthDto.Part> parts) {
        return parts.stream().map(HealthDto.Part::name).toList();
    }
}
