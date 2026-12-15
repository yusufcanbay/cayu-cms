package de.cayu.cms.core.form.control;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.form.entity.FormBlocked;
import de.cayu.cms.core.publish.control.SiteClock;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spam held off is counted in memory and written once a minute (Fable review 16.11., 8b): the admin sees the number at once, writing does not
 * count it twice, and ids that cannot be saved do not stay.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormBlockedServiceTest {

    private static final String FORMS = "/api/admin/forms/";
    /** Spam of one minute for the form of the test. */
    private static final int HELD_OFF = 3;

    @Inject
    FormBlockedService service;

    @Inject
    FormBlockedRepository repository;

    @Inject
    SiteClock siteClock;

    private String formId;

    @BeforeEach
    void form() throws Throwable {
        // what earlier tests left in memory goes first
        VertxContextSupport.subscribeAndAwait(() -> this.service.write());
        final Map<String, Object> definition = Map.of("fields", List.of(Map.of("id", "name", "type", "text", "label", Map.of("de", "Name"))));
        this.formId = given().contentType(ContentType.JSON).body(Map.of("name", "Zähler", "recipientEmail", "zaehler@example.org", "definition", definition))
                .when().post(FORMS).then().statusCode(201).extract().path("id");
    }

    @AfterEach
    void removeForm() {
        given().when().delete(FORMS + this.formId).then().statusCode(204);
    }

    @Test
    void theCountIsSeenAtOnceAndWrittenOnce() throws Throwable {
        final UUID form = UUID.fromString(this.formId);
        for (int i = 0; i < HELD_OFF; i++) {
            VertxContextSupport.subscribeAndAwait(() -> this.service.record(form));
        }
        // not written yet: nothing in the database, the admin sees it all the same
        assertThat(this.stored(form)).isZero();
        assertThat(this.shown(form)).isEqualTo(HELD_OFF);

        VertxContextSupport.subscribeAndAwait(() -> this.service.write());
        assertThat(this.stored(form)).isEqualTo(HELD_OFF);
        // written, no longer in memory: not counted twice
        assertThat(this.shown(form)).isEqualTo(HELD_OFF);

        // the next minute adds to the day's row
        VertxContextSupport.subscribeAndAwait(() -> this.service.record(form));
        VertxContextSupport.subscribeAndAwait(() -> this.service.write());
        assertThat(this.stored(form)).isEqualTo(HELD_OFF + 1);
    }

    @Test
    void anIdThatCannotBeSavedIsDroppedNotKept() throws Throwable {
        // a made-up id from a foreign page: no form, the database refuses it
        final UUID madeUp = UUID.randomUUID();
        VertxContextSupport.subscribeAndAwait(() -> this.service.record(madeUp));
        VertxContextSupport.subscribeAndAwait(() -> this.service.write());
        assertThat(this.shown(madeUp)).isZero();
    }

    @Test
    void madeUpIdsFillNoMoreThanTheirMost() throws Throwable {
        for (int i = 0; i < FormBlockedService.MAX_PENDING; i++) {
            final UUID madeUp = UUID.randomUUID();
            VertxContextSupport.subscribeAndAwait(() -> this.service.record(madeUp));
        }
        // the most is reached: a further form is not counted …
        final UUID form = UUID.fromString(this.formId);
        VertxContextSupport.subscribeAndAwait(() -> this.service.record(form));
        assertThat(this.shown(form)).isZero();
        // … until the minute has written (and dropped) the others
        VertxContextSupport.subscribeAndAwait(() -> this.service.write());
        VertxContextSupport.subscribeAndAwait(() -> this.service.record(form));
        assertThat(this.shown(form)).isEqualTo(1);
    }

    private int shown(final UUID form) throws Throwable {
        final Map<UUID, Integer> counts = VertxContextSupport.subscribeAndAwait(() -> this.service.lastDays());
        return counts.getOrDefault(form, 0);
    }

    private int stored(final UUID form) throws Throwable {
        final List<FormBlocked> rows = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> this.repository.since(this.siteClock.today().minusDays(FormBlockedService.DAYS))));
        return rows.stream().filter(row -> row.getFormId().equals(form)).mapToInt(FormBlocked::getCount).sum();
    }
}
