package de.cayu.cms.core.health.control;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.health.boundary.HealthDto;
import de.cayu.cms.core.mail.boundary.WarningsDto;
import de.cayu.cms.core.mail.control.WarningMail;
import de.cayu.cms.core.mail.control.WarningSettings;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

import static org.assertj.core.api.Assertions.assertThat;

/** Mails of a warning: when something new is wrong, when something is fine again, once a day while it lasts — the website from outside only twice. */
@QuarkusTest
class ServerWarningsTest {

    private static final String TO = "technik@praxis-muster.de";
    private static final Instant NOW = Instant.parse("2026-11-13T12:00:00Z");
    private static final HealthDto.Part DISK_LOW = HealthDto.Part.down("disk", "diskLow");
    private static final HealthDto.Part BACKUP_OLD = HealthDto.Part.down("backup", "backupOld");
    private static final HealthDto.Part OUTSIDE_DOWN = HealthDto.Part.down("outside", "notReachable");
    private static final HealthDto.Part CERTIFICATE_INVALID = HealthDto.Part.down("certificate", "certificateInvalid");
    private static final HealthDto.Part DATABASE = HealthDto.Part.fine("database");

    @Inject
    MockMailbox mailbox;

    @Inject
    HealthService healthService;

    @Inject
    ServerWatch serverWatch;

    @Inject
    WarningSettings warningSettings;

    @Inject
    WarningMail warningMail;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteSettingRepository siteSettingRepository;

    private ServerWarnings warnings;

    @BeforeEach
    void setUp() throws Throwable {
        TestSettings.siteWithLanguages();
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(TO, null)));
        this.mailbox.clear();
        // a fresh one each time: what was mailed is kept in memory
        this.warnings = new ServerWarnings();
        this.warnings.healthService = this.healthService;
        this.warnings.serverWatch = this.serverWatch;
        this.warnings.warningMail = this.warningMail;
        this.warnings.siteConfig = this.siteConfig;
    }

    @AfterEach
    void back() throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto("", null)));
    }

    @Test
    void somethingNewIsMailedOnceAndThenOnceADay() throws Throwable {
        this.warn(NOW, DATABASE, DISK_LOW);
        final Mail first = this.onlyMail();
        assertThat(first.getSubject()).isEqualTo("Praxis Muster: Auf dem Server stimmt etwas nicht");
        assertThat(first.getText()).contains("Neu:", "• Speicherplatz: fast voll", "http://localhost:8080/admin/settings");
        this.warn(NOW.plus(Duration.ofHours(1)), DATABASE, DISK_LOW);
        assertThat(this.mails()).isEmpty();
        this.warn(NOW.plus(ServerWarnings.REMIND_AFTER), DATABASE, DISK_LOW);
        final Mail reminder = this.onlyMail();
        assertThat(reminder.getSubject()).startsWith("Erinnerung");
        assertThat(reminder.getText()).contains("Weiterhin:", "• Speicherplatz");
    }

    @Test
    void whatIsFineAgainIsMailedToo() throws Throwable {
        this.warn(NOW, DISK_LOW, BACKUP_OLD);
        assertThat(this.onlyMail().getText()).contains("• Speicherplatz", "• Sicherung: die letzte ist älter als einen Tag");
        this.warn(NOW.plus(Duration.ofMinutes(15)), BACKUP_OLD);
        final Mail better = this.onlyMail();
        assertThat(better.getSubject()).isEqualTo("Praxis Muster: Ein Problem ist behoben, etwas stimmt noch nicht");
        assertThat(better.getText()).contains("Behoben:\n• Speicherplatz", "Weiterhin:\n• Sicherung");
        this.warn(NOW.plus(Duration.ofMinutes(30)), DATABASE);
        final Mail clear = this.onlyMail();
        assertThat(clear.getSubject()).isEqualTo("Praxis Muster: Wieder alles in Ordnung");
        assertThat(clear.getText()).contains("wieder alles in Ordnung", "Behoben:\n• Sicherung");
        this.warn(NOW.plus(Duration.ofDays(2)), DATABASE);
        assertThat(this.mails()).isEmpty();
    }

    @Test
    void theWebsiteFromOutsideCountsOnlyWhenItDidNotAnswerTwice() throws Throwable {
        this.warn(NOW, OUTSIDE_DOWN, CERTIFICATE_INVALID);
        assertThat(this.mails()).isEmpty();
        this.warn(NOW.plus(Duration.ofMinutes(15)), HealthDto.Part.fine("outside"));
        this.warn(NOW.plus(Duration.ofMinutes(30)), OUTSIDE_DOWN);
        assertThat(this.mails()).isEmpty();
        this.warn(NOW.plus(Duration.ofMinutes(45)), OUTSIDE_DOWN, CERTIFICATE_INVALID);
        assertThat(this.onlyMail().getText()).contains("• Website von außen: antwortet unter ihrer Adresse nicht", "• HTTPS-Zertifikat: ist ungültig");
    }

    @Test
    void aPartDownWithoutAProblemIsNamedAlone() throws Throwable {
        this.warn(NOW, HealthDto.Part.down("build", null));
        assertThat(this.onlyMail().getText()).contains("• Erstellen der Website\n");
    }

    @Test
    void withoutAnAddressAProblemIsMailedAsSoonAsThereIsOne() throws Throwable {
        final SiteSetting before = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> this.siteSettingRepository.findById("addresses")));
        try {
            TestSettings.put("addresses", "{\"list\": []}");
            VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto("", null)));
            this.warn(NOW, DISK_LOW);
            this.warn(NOW.plus(Duration.ofMinutes(15)), DISK_LOW);
            assertThat(this.mailbox.getTotalMessagesSent()).isZero();
            VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(TO, null)));
            this.warn(NOW.plus(Duration.ofMinutes(30)), DISK_LOW);
            assertThat(this.onlyMail().getText()).contains("Neu:", "• Speicherplatz: fast voll");
        } finally {
            final String value = before == null ? "{\"list\": []}" : before.getValue().toString();
            TestSettings.put("addresses", value);
        }
    }

    @Test
    void locallyNothingIsChecked() throws Throwable {
        assertThat(this.serverWatch.onServer()).isFalse();
        VertxContextSupport.subscribeAndAwait(() -> this.warnings.check());
        assertThat(this.mails()).isEmpty();
    }

    private void warn(final Instant now, final HealthDto.Part... parts) throws Throwable {
        final HealthDto report = new HealthDto(false, List.of(parts));
        VertxContextSupport.subscribeAndAwait(() -> this.warnings.warn(report, now));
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
