package de.cayu.cms.core.auth;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/** A provider given by the installation (CAYU_OIDC_*) holds: the admin shows it — never its secret — and cannot change it. */
@QuarkusTest
@TestProfile(OidcInstallationTest.Installed.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class OidcInstallationTest {

    private static final String OIDC = "/api/admin/settings/oidc";
    private static final int OK = 200;

    public static class Installed implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("cayu.oidc.issuer", "https://login.stadt.example/realms/schulen", "cayu.oidc.client-id", "schule-12",
                    "cayu.oidc.secret", "Stadt-Geheim");
        }
    }

    @Test
    void installationsProviderIsShownWithoutSecretAndItsHostAsName() {
        given().when().get(OIDC).then().statusCode(200)
                .body("source", is("installation"))
                .body("issuer", is("https://login.stadt.example/realms/schulen"))
                .body("clientId", is("schule-12"))
                .body("name", is("login.stadt.example"))
                .body("hasSecret", is(true))
                .body("secret", nullValue());
    }

    @Test
    void signInPageLearnsTheNameOfTheLogin() {
        given().when().get("/api/auth/status").then().statusCode(OK).body("oidc", is("login.stadt.example"));
    }

    @Test
    void adminCannotReplaceIt() {
        given().contentType(ContentType.JSON)
                .body(Map.of("issuer", "https://login.example.org", "clientId", "eigene", "secret", "x", "name", "Eigener"))
                .when().put(OIDC).then().statusCode(409).body("code", is("oidc.installation"));
        given().when().get(OIDC).then().body("source", is("installation"));
    }
}
