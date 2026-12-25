package de.cayu.cms.core.mail.control;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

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
import de.cayu.cms.core.mail.boundary.WarningsDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

import static org.assertj.core.api.Assertions.assertThat;

/** The one way to mail the people responsible: whether a mail went out, and one line in the log while there is no address. */
@QuarkusTest
class WarningMailTest {

    private static final String TO = "technik@praxis-muster.de";
    private static final String ADDRESSES = "addresses";
    private static final String NO_ADDRESSES = "{\"list\": []}";

    @Inject
    WarningMail warningMail;

    @Inject
    WarningSettings warningSettings;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    MockMailbox mailbox;

    private final List<String> logged = new ArrayList<>();
    private final Logger log = Logger.getLogger(WarningMail.class.getName());
    private final Handler handler = new Handler() {
        @Override
        public void publish(final LogRecord line) {
            WarningMailTest.this.logged.add(line.getMessage());
        }

        @Override
        public void flush() {
            // nothing is held back
        }

        @Override
        public void close() {
            // nothing is open
        }
    };
    private String addressesBefore;

    @BeforeEach
    void withoutAnyAddress() throws Throwable {
        TestSettings.siteWithLanguages();
        final SiteSetting before = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> this.siteSettingRepository.findById(ADDRESSES)));
        this.addressesBefore = before == null ? NO_ADDRESSES : before.getValue().toString();
        TestSettings.put(ADDRESSES, NO_ADDRESSES);
        // with an address first: another test may have logged the missing one already
        this.address(TO);
        this.send();
        this.mailbox.clear();
        this.log.addHandler(this.handler);
    }

    @AfterEach
    void back() throws Throwable {
        this.log.removeHandler(this.handler);
        this.address("");
        TestSettings.put(ADDRESSES, this.addressesBefore);
    }

    @Test
    void aMissingAddressIsLoggedOnceUntilThereWasOneAgain() throws Throwable {
        this.address("");
        assertThat(this.send()).isFalse();
        assertThat(this.send()).isFalse();
        assertThat(this.logged).hasSize(1);
        assertThat(this.mailbox.getTotalMessagesSent()).isZero();

        this.address(TO);
        assertThat(this.send()).isTrue();
        assertThat(this.mailbox.getMailsSentTo(TO)).hasSize(1);

        this.address("");
        assertThat(this.send()).isFalse();
        assertThat(this.logged).hasSize(2);
    }

    private void address(final String to) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.warningSettings.save(new WarningsDto(to, null)));
    }

    private boolean send() throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> this.warningMail.send((to, site) -> Mail.withText(to, site.name(), "Text")));
    }
}
