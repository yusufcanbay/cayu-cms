package de.cayu.cms.core.update.control;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.health.boundary.WarningsDto;
import de.cayu.cms.core.health.control.WarningSettings;
import de.cayu.cms.core.mail.control.MailSender;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.setting.control.SiteSettingsService;

import static org.assertj.core.api.Assertions.assertThat;

/** Mails about versions: a version with new features and a failed update, each once — also after a restart; a fix is not mailed. */
@QuarkusTest
class UpdateNoticeTest {

    private static final String TO = "technik@praxis-muster.de";

    @TempDir
    Path state;

    @Inject
    MockMailbox mailbox;

    @Inject
    WarningSettings warningSettings;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    MailSender mailSender;

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void setUp() throws Throwable {
        TestSettings.siteWithLanguages();
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(TO, null)));
        Files.createDirectories(this.state.resolve(UpdateState.FOLDER));
        this.write(UpdateState.RUNNING, "v0.1.1");
        this.mailbox.clear();
    }

    @AfterEach
    void back() throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto("", null)));
    }

    @Test
    void aVersionWithNewFeaturesIsMailedOnceEvenAfterARestart() throws Throwable {
        this.write(UpdateState.AVAILABLE, "v0.2.0");
        this.mailNew();
        final Mail mail = this.onlyMail();
        assertThat(mail.getSubject()).isEqualTo("Praxis Muster: Neue Version v0.2.0 von CaYu");
        assertThat(mail.getText()).contains("v0.2.0", "jetzt läuft v0.1.1", "http://localhost:8080/admin/settings");
        this.mailNew();
        assertThat(this.mails()).isEmpty();
        // a new start of core: a fresh one, what was mailed lies in the state folder
        this.mailNew();
        assertThat(this.mails()).isEmpty();
    }

    @Test
    void aFixIsNotMailed() throws Throwable {
        this.write(UpdateState.AVAILABLE, "v0.1.2");
        this.mailNew();
        assertThat(this.mails()).isEmpty();
    }

    @Test
    void aFailedUpdateIsMailedOnce() throws Throwable {
        this.write(UpdateState.AVAILABLE, "v0.1.2");
        this.write(UpdateState.FAILED, "v0.1.2\n");
        this.mailNew();
        final Mail mail = this.onlyMail();
        assertThat(mail.getSubject()).isEqualTo("Praxis Muster: Update auf v0.1.2 hat nicht geklappt");
        assertThat(mail.getText()).contains("Es läuft weiter v0.1.1", "backups/update.log");
        this.mailNew();
        assertThat(this.mails()).isEmpty();
    }

    private void mailNew() throws Throwable {
        final UpdateNotice notice = new UpdateNotice();
        final UpdateState updateState = new UpdateState();
        updateState.stateConfig = () -> this.state;
        notice.updateState = updateState;
        notice.stateConfig = () -> this.state;
        notice.warningSettings = this.warningSettings;
        notice.siteSettingsService = this.siteSettingsService;
        notice.mailSender = this.mailSender;
        notice.siteConfig = this.siteConfig;
        VertxContextSupport.subscribeAndAwait(notice::mailNew);
    }

    private void write(final String name, final String content) throws IOException {
        Files.writeString(this.state.resolve(UpdateState.FOLDER).resolve(name), content);
    }

    private List<Mail> mails() {
        final List<Mail> sent = List.copyOf(this.mailbox.getMailsSentTo(TO));
        this.mailbox.clear();
        return sent;
    }

    private Mail onlyMail() {
        final List<Mail> sent = this.mails();
        assertThat(sent).hasSize(1);
        return sent.getFirst();
    }
}
