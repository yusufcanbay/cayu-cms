package de.cayu.cms.core.form;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.form.control.RateLimiter;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;

/**
 * Long answers: a text as long as the form allows arrives in every script — sent, a letter is one byte (a), six (Cyrillic, "%D1%8F") or nine (Chinese,
 * "%E8%AA%9E"). And the largest request the endpoint takes, exactly and one byte more.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormSizeTest {

    private static final String RECIPIENT = "praxis@example.org";
    /** The longest answer a form can allow (FormDefinition.MAX_TEXT). */
    private static final int LONGEST = 10_000;
    private static final int KILOBYTE = 1024;
    /** The largest request (PublicFormResource.MAX_BODY). */
    private static final int LARGEST_BODY = 256 * KILOBYTE;
    /** With the charset: without one the test client would add ISO-8859-1, which no browser does. */
    private static final String BROWSER_FORM = "application/x-www-form-urlencoded; charset=UTF-8";
    private static final String CYRILLIC = "я";
    private static final String CHINESE = "語";
    /** The test runs in services/core. */
    private static final Path CADDYFILE = Path.of("../../docker/Caddyfile");
    private static final String FORMS_IN_CADDY = "handle /api/form/*";

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @Test
    void theLongestAnswerArrivesInEveryScript() {
        final String form = this.form();
        for (final String letter : List.of("a", CYRILLIC, CHINESE)) {
            final String longest = letter.repeat(LONGEST);
            this.mailbox.clear();
            this.send(form, "first=" + encoded(longest), "/sent/");
            assertThat(this.mailbox.getMailsSentTo(RECIPIENT).getFirst().getText()).contains(longest);
            // one letter more: refused with the page that says so, not with an empty error page
            this.send(form, "first=" + encoded(longest + letter), "/failed/");
        }
    }

    @Test
    void theLargestRequestIsTakenAndOneByteMoreIsRefused() {
        final String form = this.form();
        final String full = encoded(CHINESE.repeat(LONGEST));
        final String start = "first=" + full + "&second=" + full + "&third=";
        final int rest = LARGEST_BODY - start.length();
        final int letterLength = encoded(CHINESE).length();
        final String largest = start + encoded(CHINESE.repeat(rest / letterLength)) + "a".repeat(rest % letterLength);
        assertThat(largest).hasSize(LARGEST_BODY);
        this.send(form, largest, "/sent/");
        this.send(form, largest + "a", "/failed/");
    }

    /** Caddy in front of core refuses first: it must let through what core takes. */
    @Test
    void caddyLetsTheSameSizeThrough() throws IOException {
        final String caddyfile = Files.readString(CADDYFILE);
        final String forms = caddyfile.substring(caddyfile.indexOf(FORMS_IN_CADDY));
        final String block = forms.substring(0, forms.indexOf("reverse_proxy"));
        assertThat(block).contains("max_size " + LARGEST_BODY / KILOBYTE + "KiB");
    }

    private void send(final String form, final String body, final String answer) {
        given().redirects().follow(false).header("Origin", "http://localhost:8080").contentType(BROWSER_FORM).body(body)
                .when().post("/api/form/" + form).then().statusCode(303).header("Location", endsWith(answer));
    }

    private static String encoded(final String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** Three long texts, none required. */
    private String form() {
        final List<Map<String, Object>> fields = List.of(longText("first"), longText("second"), longText("third"));
        return given().contentType(ContentType.JSON).body(Map.of("name", "Kontakt", "recipientEmail", RECIPIENT, "definition", Map.of("fields", fields)))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private static Map<String, Object> longText(final String id) {
        return Map.of("id", id, "type", "textarea", "label", Map.of("de", id), "maxLength", LONGEST);
    }
}
