package de.cayu.cms.core.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.country.TestCountries;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.update.control.UpdateLock;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/** While an update runs, the admin may look but not change anything — and a lock left behind by a broken-off update no longer counts. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class UpdateLockTest {

    private static final String COUNTRY = "/api/admin/settings/country";

    @Inject
    SiteConfig siteConfig;

    private Path lock() {
        return this.siteConfig.dir().toAbsolutePath().resolve(UpdateLock.FILE);
    }

    private void lockSince(final Instant started) throws IOException {
        Files.createDirectories(this.lock().getParent());
        Files.writeString(this.lock(), started.getEpochSecond() + "\n");
    }

    @AfterEach
    void unlock() throws IOException {
        Files.deleteIfExists(this.lock());
    }

    @Test
    void whileAnUpdateRunsTheAdminLooksButChangesNothing() throws IOException {
        this.lockSince(Instant.now());
        given().when().get(COUNTRY).then().statusCode(200);
        given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put(COUNTRY).then().statusCode(503)
                .body("code", is("update.running"));
        this.unlock();
        given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put(COUNTRY).then().statusCode(200);
    }

    @Test
    void whileAnUpdateRunsNoPasskeyIsMadeTheWayBackWouldRemoveIt() throws IOException {
        this.lockSince(Instant.now());
        given().contentType(ContentType.JSON).body("{}").when().post("/api/auth/register").then().statusCode(503).body("code", is("update.running"));
        given().contentType(ContentType.JSON).body("{}").when().post("/api/auth/setup").then().statusCode(503).body("code", is("update.running"));
        // signing in stays possible
        given().contentType(ContentType.JSON).body("{}").when().post("/api/auth/login").then().statusCode(not(503));
    }

    @Test
    void aLockLeftBehindNoLongerCounts() throws IOException {
        this.lockSince(Instant.now().minus(Duration.ofMinutes(31)));
        given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put(COUNTRY).then().statusCode(200);
    }
}
