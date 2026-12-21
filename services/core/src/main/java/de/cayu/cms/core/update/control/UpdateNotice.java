package de.cayu.cms.core.update.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.mailer.Mail;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.health.control.ServerWatch;
import de.cayu.cms.core.health.control.StateConfig;
import de.cayu.cms.core.health.control.WarningSettings;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.MailMessages;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.update.boundary.UpdateDto;

/**
 * Mails what a person has to know about versions, to where the warnings of the server go (WarningSettings): a new version with new features
 * (a person starts it in the admin) and an update that failed. Each once — what was mailed is kept in {@value #MAILED} of the state folder, so a
 * restart of core does not mail it again. A fix that worked is not mailed: it only shows in the admin.
 */
@ApplicationScoped
public class UpdateNotice {

    static final String MAILED = "update-mailed";
    /** The lines of {@value #MAILED}: what was mailed, e.g. "available v0.2.0", "failed v0.1.4". */
    static final String AVAILABLE = "available ";
    static final String FAILED = "failed ";

    @Inject
    UpdateState updateState;

    @Inject
    StateConfig stateConfig;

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

    /** What to mail about a version: a new one ({@code failed} false) or one whose update failed. */
    record Notice(String version, boolean failed) {

        String line() {
            if (this.failed) {
                return FAILED + this.version;
            }
            return AVAILABLE + this.version;
        }
    }

    // the server writes its state at night and after updates: every 15 minutes is soon enough, like the warnings
    @Scheduled(every = "15m", delayed = "3m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    Uni<Void> check() {
        if (!this.serverWatch.onServer()) {
            return Uni.createFrom().voidItem();
        }
        return this.mailNew();
    }

    /** Mails what is new since the last time (notices). */
    Uni<Void> mailNew() {
        final UpdateDto state = this.updateState.read();
        final List<Notice> notices = notices(state, this.mailed());
        Uni<Void> sent = Uni.createFrom().voidItem();
        for (final Notice notice : notices) {
            sent = sent.flatMap(_ -> this.send(notice, state.running()));
        }
        return sent;
    }

    /** What is new to mail: a failed update first (it matters more), then a version with new features — each only when not mailed before. */
    static List<Notice> notices(final UpdateDto state, final List<String> mailed) {
        if (!state.known()) {
            return List.of();
        }
        final List<Notice> notices = new ArrayList<>();
        if (state.failed() != null) {
            notices.add(new Notice(state.failed(), true));
        }
        // a version that just failed is not offered again in the same mail
        if (state.available() != null && state.newFeatures() && !state.available().equals(state.failed())) {
            notices.add(new Notice(state.available(), false));
        }
        return notices.stream().filter(notice -> !mailed.contains(notice.line())).toList();
    }

    private Uni<Void> send(final Notice notice, final String running) {
        final Uni<String> recipient = this.warningSettings.recipient();
        return recipient.flatMap(to -> this.mailTo(to, notice, running))
                .onFailure().recoverWithUni(error -> {
                    // not written to MAILED: the next check tries again
                    Log.warnf("update mail not sent (%s)", MailSender.failureOf(error));
                    return Uni.createFrom().voidItem();
                });
    }

    private Uni<Void> mailTo(final String to, final Notice notice, final String running) {
        if (to == null) {
            Log.warnf("update of %s not mailed: no address (Settings → Mail)", notice.version());
            return Uni.createFrom().voidItem();
        }
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(settings -> {
            final Mail mail = this.mail(to, notice, running, settings);
            return this.mailSender.send(mail);
        }).invoke(() -> this.remember(notice));
    }

    private Mail mail(final String to, final Notice notice, final String running, final SiteSettingsDto site) {
        final MailMessages texts = SiteTexts.mail(site.defaultLanguage());
        final String admin = this.siteConfig.baseUrl() + "/admin/settings";
        if (notice.failed()) {
            return Mail.withText(to, texts.updateFailedSubject(site.name(), notice.version()),
                    texts.updateFailedText(site.name(), notice.version(), running, admin));
        }
        return Mail.withText(to, texts.updateAvailableSubject(site.name(), notice.version()),
                texts.updateAvailableText(site.name(), notice.version(), running, admin));
    }

    private List<String> mailed() {
        final Path file = this.stateConfig.dir().resolve(MAILED);
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (final NoSuchFileException _) {
            // nothing mailed yet
            return List.of();
        } catch (final IOException exception) {
            Log.warnf("list of mailed updates unreadable (%s)", exception.getClass().getSimpleName());
            return List.of();
        }
    }

    private void remember(final Notice notice) {
        final Path file = this.stateConfig.dir().resolve(MAILED);
        try {
            Files.writeString(file, notice.line() + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (final IOException exception) {
            // mailed all the same; it may come once more after the next check
            Log.warnf("mailed update not noted (%s)", exception.getClass().getSimpleName());
        }
        Log.infof("update mailed: %s", notice.line());
    }
}
