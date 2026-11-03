package de.cayu.cms.core.mail;

import java.util.Map;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/** Without test mode a test mail really goes out over the typed server — and says why when it cannot. */
@QuarkusTest
@TestProfile(MailRealSendTest.RealMail.class)
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MailRealSendTest {

    public static class RealMail implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.mailer.mock", "false");
        }
    }

    @Test
    void serverThatIsNotThereIsSaidToBeUnreachable() {
        TestSettings.siteWithLanguages();
        // port 1 on this machine: nobody listens there
        final Map<String, Object> settings = Map.of("host", "localhost", "port", 1, "security", "starttls",
                "username", "praxis@example.org", "password", "x", "from", "website@example.org");
        given().contentType(ContentType.JSON).body(Map.of("settings", settings, "to", "praxis@example.org"))
                .when().post("/api/admin/settings/mail/test").then().statusCode(400).body("code", is("mail.unreachable"));
    }
}
