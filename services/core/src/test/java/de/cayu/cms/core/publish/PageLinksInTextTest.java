package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;

/**
 * A link in formatted text may lead to a page of the website, like the link of a button: stored as {@code page:<id>},
 * the website shows the page's address in each language — and follows it when the page gets a new one.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class PageLinksInTextTest {

    @Inject
    SiteConfig siteConfig;

    private String suffix;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.suffix = UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void pageLinkInTextGetsTheAddressInEachLanguageAndFollowsANewOne() throws IOException {
        final String contact = this.page(Map.of("de", Map.of("slug", "kontakt-" + this.suffix, "title", "Kontakt"),
                "en", Map.of("slug", "contact-" + this.suffix, "title", "Contact")), List.of());
        this.publish(contact);
        final String draft = this.page(Map.of("de", Map.of("slug", "entwurf-" + this.suffix, "title", "Entwurf")), List.of());
        final Map<String, Object> text = Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of(
                "de", "<p>Schreiben Sie uns über <a href=\"page:" + contact + "\">das Kontaktformular</a> oder lesen Sie "
                        + "<a href=\"page:" + draft + "\">den Entwurf</a>.</p>",
                "en", "<p>Use <a href=\"page:" + contact + "\">the contact form</a>.</p>")));
        final String start = this.page(Map.of("de", Map.of("slug", "start-" + this.suffix, "title", "Start"),
                "en", Map.of("slug", "home-" + this.suffix, "title", "Home")), List.of(text));
        this.publish(start);

        final String german = this.read("start-" + this.suffix);
        assertThat(german).contains("<a href=\"/kontakt-" + this.suffix + "/\" rel=\"noopener\">das Kontaktformular</a>")
                // a page that is not online: the words stay, the link goes
                .contains("lesen Sie den Entwurf.").doesNotContain("page:");
        assertThat(this.read("en/home-" + this.suffix)).contains("<a href=\"/en/contact-" + this.suffix + "/\" rel=\"noopener\">the contact form</a>");

        // the editor gets the text as stored: what it saves again keeps the page link
        final String preview = given().queryParam("view", "de").when().get("/api/admin/pages/" + start + "/preview")
                .then().statusCode(200).extract().asString();
        assertThat(preview).contains("href=\"page:" + contact + "\"");

        // deleting the linked page warns about it
        given().when().get("/api/admin/pages/" + contact + "/linked-from").then().statusCode(200).body("$", hasItem(start));

        // a new address: the link follows
        final int version = given().when().get("/api/admin/pages/" + contact).then().extract().path("version");
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of(
                        "de", Map.of("slug", "schreiben-" + this.suffix, "title", "Kontakt"),
                        "en", Map.of("slug", "contact-" + this.suffix, "title", "Contact")), "content", Map.of("blocks", List.of()),
                        "version", version))
                .when().put("/api/admin/pages/" + contact).then().statusCode(200);
        this.publish(contact);
        assertThat(this.read("start-" + this.suffix)).contains("<a href=\"/schreiben-" + this.suffix + "/\"");

        given().when().delete("/api/admin/pages/" + start).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + contact).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + draft).then().statusCode(204);
    }

    @Test
    void pageLinkInTheHintOfAFormGetsTheAddressToo() throws IOException {
        final String contact = this.page(Map.of("de", Map.of("slug", "kontakt-" + this.suffix, "title", "Kontakt")), List.of());
        this.publish(contact);
        final Map<String, Object> definition = Map.of("fields", List.of(Map.of("id", "name", "type", "text",
                "label", Map.of("de", "Name"), "hint", Map.of("de", "<p>Fragen? <a href=\"page:" + contact + "\">Schreiben Sie uns</a>.</p>"))));
        final String formId = given().contentType(ContentType.JSON)
                .body(Map.of("name", "Anmeldung", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        final String start = this.page(Map.of("de", Map.of("slug", "anmeldung-" + this.suffix, "title", "Anmeldung")),
                List.of(Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))));
        this.publish(start);

        assertThat(this.read("anmeldung-" + this.suffix)).contains("<a href=\"/kontakt-" + this.suffix + "/\" rel=\"noopener\">Schreiben Sie uns</a>")
                .doesNotContain("page:");

        given().when().delete("/api/admin/pages/" + start).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + contact).then().statusCode(204);
    }

    @Test
    void onlyPageLinksAreAddedNoOtherKindOfAddress() {
        final Map<String, Object> text = Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de",
                "<p><a href=\"page:" + UUID.randomUUID() + "\">gut</a> <a href=\"javascript:alert(1)\">böse</a></p>")));
        final String id = this.page(Map.of("de", Map.of("slug", "links-" + this.suffix, "title", "Links")), List.of(text));
        final String stored = given().when().get("/api/admin/pages/" + id).then().statusCode(200).extract().asString();
        assertThat(stored).contains("href=\\\"page:").doesNotContain("javascript");
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }

    private String page(final Map<String, Object> translations, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations, "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private void publish(final String id) {
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
    }

    private String read(final String path) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + path + "/index.html"));
    }
}
