package de.cayu.cms.core.form;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.form.control.RateLimiter;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.is;

/** One form, several purposes: a page chooses where the answers of its form go — admins only. */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class FormTargetTest {

    @Inject
    MockMailbox mailbox;

    @Inject
    RateLimiter rateLimiter;

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void reset() {
        TestSettings.siteWithLanguages();
        this.mailbox.clear();
        this.rateLimiter.reset();
    }

    @Test
    void pageChoosesATargetOfTheFormAndItsAnswersGoThere() throws IOException {
        final String formId = this.createForm();
        final String south = given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Süd", "recipientEmail", "sued@example.org"))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201).body("name", is("Praxis Süd"))
                .extract().path("id");
        given().when().get("/api/admin/forms/" + formId).then().statusCode(200).body("targets[0].name", is("Praxis Süd"));

        final String slug = "ziel-" + UUID.randomUUID().toString().substring(0, 8);
        final String pageId = this.page(slug, formId, south);
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);
        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
        assertThat(html).contains("<input type=\"hidden\" name=\"target\" value=\"" + south + "\">");

        this.post(formId, south).then().statusCode(303).header("Location", endsWith("/sent/"));
        assertThat(this.mailbox.getMailsSentTo("sued@example.org")).hasSize(1);
        // a target that is not one of this form's: the form's own recipient
        this.post(formId, UUID.randomUUID().toString()).then().statusCode(303);
        assertThat(this.mailbox.getMailsSentTo("praxis@example.org")).hasSize(1);

        // still in use by the page: cannot be deleted
        given().when().delete("/api/admin/forms/" + formId + "/targets/" + south).then().statusCode(409).body("code", is("form.targetInUse"));
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId + "/targets/" + south).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void editorsKeepTheTargetAsItIsButCannotChooseOne() {
        final String formId = UUID.randomUUID().toString();
        // a new form block with a target: only admins
        this.pageBody("editor-ziel", formId, UUID.randomUUID().toString()).then().statusCode(400).body("code", is("form.targetAdminOnly"));
        // without: fine — and saved again unchanged, too
        final String pageId = this.pageBody("editor-ohne-ziel", formId, null).then().statusCode(201).extract().path("id");
        final int version = given().when().get("/api/admin/pages/" + pageId).then().extract().path("version");
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", "editor-ohne-ziel", "title", "Ohne")),
                        "content", this.content(formId, UUID.randomUUID().toString()), "version", version))
                .when().put("/api/admin/pages/" + pageId).then().statusCode(400).body("code", is("form.targetAdminOnly"));
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", "editor-ohne-ziel", "title", "Ohne")),
                        "content", this.content(formId, null), "version", version))
                .when().put("/api/admin/pages/" + pageId).then().statusCode(200);
    }

    private String page(final String slug, final String formId, final String target) {
        return this.pageBody(slug, formId, target).then().statusCode(201).extract().path("id");
    }

    private io.restassured.response.Response pageBody(final String slug, final String formId, final String target) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Kontakt")), "content", this.content(formId, target)))
                .when().post("/api/admin/pages");
    }

    private Map<String, Object> content(final String formId, final String target) {
        final Map<String, Object> data = new HashMap<>(Map.of("form", formId));
        if (target != null) {
            data.put("target", target);
        }
        return Map.of("blocks", List.of(Map.of("type", "form", "id", "f1", "data", data)));
    }

    private io.restassured.response.Response post(final String formId, final String target) {
        final RequestSpecification request = given().redirects().follow(false).header("Origin", "http://localhost:8080");
        Map.of("view", "de", "name", "Anna Beispiel", "consent", "on", "website", "", "target", target).forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }

    private String createForm() {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name"), "required", true)));
        return given().contentType(ContentType.JSON)
                .body(Map.of("name", "Kontakt", "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }
}
