package de.cayu.cms.core.accessibility;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;

/** The hints of a page as the editor and the publish dialog get them, and the overview of the whole website. */
@QuarkusTest
@TestSecurity(user = "test-editor", roles = "EDITOR")
class AccessibilityAdminResourceTest {

    private static final String CHECK = "/api/admin/accessibility";

    @BeforeEach
    void site() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void pageGetsItsHintsWithBlockAndField() {
        final String suffix = UUID.randomUUID().toString().substring(0, 8);
        final String contact = this.page("kontakt-" + suffix, "Kontakt", List.of());
        // the same page from the text and from a button: one target, no hint — the links are compared as on the website
        final String id = this.page("hinweise-" + suffix, "Hinweise", List.of(
                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de",
                        "<p>WICHTIG BITTE VORHER ANRUFEN. Den Bogen gibt es <a href=\"/bogen/\">hier</a>. "
                                + "Fragen? <a href=\"page:" + contact + "\">Kontakt</a></p>"))),
                Map.of("type", "button", "id", "k1", "data", Map.of("label", Map.of("de", "Kontakt"), "link", "page:" + contact))));

        given().queryParam("view", "de").when().get(CHECK + "/pages/" + id).then().statusCode(200)
                // the contact page is not online yet: the website would leave the button out
                .body("rule", contains("capitals", "linkVague", "buttonWithoutTarget"))
                .body("[1].blockId", is("t1")).body("[1].field", is("text")).body("[1].text", is("hier"));
        // a view the page does not have
        given().queryParam("view", "fr").when().get(CHECK + "/pages/" + id).then().statusCode(400);

        // the overview: every page in every view, the ones with nothing to do as well
        given().when().get(CHECK).then().statusCode(200)
                .body("find { it.pageId == '" + id + "' && it.view == 'de' }.hints.rule", contains("capitals", "linkVague", "buttonWithoutTarget"))
                .body("find { it.pageId == '" + id + "' && it.view == 'de' }.title", is("Hinweise"))
                .body("find { it.pageId == '" + contact + "' }.hints", empty())
                .body("pageId", hasItem(contact));

        this.delete(id);
        this.delete(contact);
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void choosingTheSignLanguagePageNeedsABody() {
        given().contentType(ContentType.JSON).when().put(CHECK + "/sign-language").then().statusCode(400);
        // none chosen is a choice too
        given().contentType(ContentType.JSON).body("{\"pageId\": null}").when().put(CHECK + "/sign-language").then().statusCode(200);
    }

    @Test
    @TestSecurity
    void onlyForPeopleSignedIn() {
        given().when().get(CHECK).then().statusCode(401);
    }

    private String page(final String slug, final String title, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", title)),
                        "content", Map.of("blocks", blocks)))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private void delete(final String id) {
        given().when().delete("/api/admin/pages/" + id).then().statusCode(204);
    }
}
