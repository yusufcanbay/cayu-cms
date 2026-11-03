package de.cayu.cms.core.auth;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.auth.control.RecoveryService;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;

@QuarkusTest
class RecoveryServiceTest {

    @Inject
    RecoveryService recoveryService;

    @Test
    void createsAnAdminOrInvitesTheExistingOne() throws Throwable {
        final RecoveryService.Recovery first = VertxContextSupport.subscribeAndAwait(() -> this.recoveryService.recover("Notfall Person"));
        assertThat(first.created()).isTrue();
        given().when().get("/api/auth/invite/" + first.inviteToken()).then().statusCode(200).body("name", is("Notfall Person"));

        // same name (case-insensitive) → new link for the same person, nobody new
        final RecoveryService.Recovery second = VertxContextSupport.subscribeAndAwait(() -> this.recoveryService.recover("notfall person"));
        assertThat(second.created()).isFalse();
        assertThat(second.inviteToken()).isNotEqualTo(first.inviteToken());
        assertThat(second.name()).isEqualTo("Notfall Person");
    }

    @Test
    void nameIsRequired() {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> VertxContextSupport.subscribeAndAwait(() -> this.recoveryService.recover("  ")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
