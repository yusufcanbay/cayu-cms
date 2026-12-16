package de.cayu.cms.core.auth;

import tools.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import de.cayu.cms.core.setting.entity.SiteSetting;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class OidcSettingsTest {

    private static final String OIDC = "/api/admin/settings/oidc";
    private static final String SECRET = "Geheim-123!";
    /** Longest issuer the column (VARCHAR 255) takes: "https://" + host + path filled up to it. */
    private static final int ISSUER_MAX = 255;
    /** Longest name on the sign-in button. */
    private static final int NAME_MAX = 60;

    @BeforeEach
    void clean() {
        given().when().delete(OIDC).then().statusCode(200);
    }

    @AfterEach
    void back() {
        given().when().delete(OIDC).then().statusCode(200);
    }

    @Test
    void withoutSettingsNoProviderAndTheCallbackToEnter() {
        given().when().get(OIDC).then().statusCode(200)
                .body("source", is("none"))
                .body("hasSecret", is(false))
                .body("redirectUri", is("http://localhost:8091/api/auth/oidc/callback"));
        given().when().get("/api/auth/status").then().statusCode(200).body("oidc", is(""));
    }

    @Test
    void savedProviderNamesTheSignInButtonButOnlyWithItsSecret() {
        this.save(this.settings(SECRET)).then().statusCode(200);
        given().when().get("/api/auth/status").then().body("oidc", is("Schul-Login"));
        // without a secret it cannot sign anyone in: not offered
        this.save(this.settings("")).then().statusCode(200);
        given().when().get("/api/auth/status").then().body("oidc", is(""));
    }

    @Test
    void secretIsSealedNeverReturnedKeptAndRemoved() throws Throwable {
        this.save(this.settings(SECRET)).then().statusCode(200)
                .body("source", is("admin")).body("issuer", is("https://93.184.215.14/realms/schule"))
                .body("hasSecret", is(true)).body("secret", nullValue());
        final JsonNode stored = this.stored();
        assertThat(stored.path("secret").asString()).startsWith("v1:");
        assertThat(stored.toString()).doesNotContain(SECRET);

        // without a secret the stored one stays; "" removes it
        this.save(this.settings(null)).then().statusCode(200).body("hasSecret", is(true));
        assertThat(this.stored().path("secret").asString()).isEqualTo(stored.path("secret").asString());
        this.save(this.settings("")).then().statusCode(200).body("hasSecret", is(false));
    }

    @Test
    void anotherProviderOrClientNeedsTheSecretTypedAgain() {
        this.save(this.settings(SECRET)).then().statusCode(200).body("hasSecret", is(true));
        final Map<String, Object> otherIssuer = this.settings(null);
        otherIssuer.put("issuer", "https://93.184.215.15");
        this.save(otherIssuer).then().statusCode(200).body("hasSecret", is(false));

        this.save(this.settings(SECRET)).then().statusCode(200).body("hasSecret", is(true));
        final Map<String, Object> otherClient = this.settings(null);
        otherClient.put("clientId", "andere-schule");
        this.save(otherClient).then().statusCode(200).body("hasSecret", is(false));
    }

    @Test
    void onlyHttpsIssuersAndPlainNamesAreAccepted() {
        final Map<String, Object> plainHttp = this.settings(SECRET);
        plainHttp.put("issuer", "http://93.184.215.14");
        this.save(plainHttp).then().statusCode(400);
        final Map<String, Object> withQuery = this.settings(SECRET);
        withQuery.put("issuer", "https://93.184.215.14/?x=1");
        this.save(withQuery).then().statusCode(400);
        final Map<String, Object> markup = this.settings(SECRET);
        markup.put("name", "<b>Login</b>");
        this.save(markup).then().statusCode(400);
        final Map<String, Object> spacedClient = this.settings(SECRET);
        spacedClient.put("clientId", "eine schule");
        this.save(spacedClient).then().statusCode(400);
    }

    @Test
    void anAddressInTheOwnNetworkIsRefusedForSavingAndChecking() {
        // quarkus-oidc fetches from the address on every sign-in: like a webhook, never into the server's own network
        for (final String inside : new String[] {"https://10.0.0.5/realms/schule", "https://169.254.169.254/latest", "https://[::1]/"}) {
            final Map<String, Object> settings = this.settings(SECRET);
            settings.put("issuer", inside);
            this.save(settings).then().statusCode(400).body("code", is("oidc.private"));
            given().contentType(ContentType.JSON).body(settings).when().post(OIDC + "/test").then().statusCode(400).body("code", is("oidc.private"));
        }
        given().when().get(OIDC).then().body("source", is("none"));
    }

    @Test
    void issuerAndNameAtTheirLimitsAndOneBeyond() {
        final String start = "https://93.184.215.14/";
        final Map<String, Object> longest = this.settings(SECRET);
        longest.put("issuer", start + "a".repeat(ISSUER_MAX - start.length()));
        longest.put("name", "n".repeat(NAME_MAX));
        this.save(longest).then().statusCode(200);
        final Map<String, Object> issuerTooLong = this.settings(SECRET);
        issuerTooLong.put("issuer", start + "a".repeat(ISSUER_MAX - start.length() + 1));
        this.save(issuerTooLong).then().statusCode(400);
        final Map<String, Object> nameTooLong = this.settings(SECRET);
        nameTooLong.put("name", "n".repeat(NAME_MAX + 1));
        this.save(nameTooLong).then().statusCode(400);
    }

    @Test
    void exportLeavesTheProviderOut() {
        this.save(this.settings(SECRET)).then().statusCode(200);
        final byte[] zip = given().when().get("/api/admin/export").then().statusCode(200).extract().asByteArray();
        assertThat(new String(zip, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("93.184.215.14");
    }

    private Map<String, Object> settings(final String secret) {
        final Map<String, Object> settings = new HashMap<>(Map.of("issuer", "https://93.184.215.14/realms/schule", "clientId", "cayu-schule",
                "name", "Schul-Login"));
        settings.put("secret", secret);
        return settings;
    }

    private Response save(final Map<String, Object> settings) {
        return given().contentType(ContentType.JSON).body(settings).when().put(OIDC);
    }

    private JsonNode stored() throws Throwable {
        final SiteSetting setting = VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(
                () -> Panache.getSession().flatMap(session -> session.find(SiteSetting.class, "oidc"))));
        return setting.getValue();
    }
}
