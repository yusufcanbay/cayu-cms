package de.cayu.cms.core.accessibility;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.footer.control.FooterJson;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * The accessibility statement made from what CaYu knows and what the admin says — as a draft that stays offline until
 * every [[…]] spot is filled in, linked in the footer, in easy language too.
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class StatementTest {

    private static final String STATEMENT = "/api/admin/accessibility/statement";
    private static final String FOOTER = "/api/admin/footer";

    private String vaguePage;
    private List<Map<String, Object>> footerBefore;

    @BeforeEach
    void setUp() {
        TestSettings.siteWithLanguages();
    }

    /** A page with a vague link — a barrier the check finds — and the footer as it was. */
    private void pageWithBarrier() {
        this.footerBefore = given().when().get("/api/admin/menus/FOOTER").then().extract().path("$");
        final String slug = "anmeldung-" + UUID.randomUUID().toString().substring(0, 8);
        this.vaguePage = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Anmeldung")),
                        "content", Map.of("blocks", List.of(Map.of("type", "text", "id", "t1",
                                "data", Map.of("text", Map.of("de", "<p>Den Bogen gibt es <a href=\"/bogen/\">hier</a>.</p>")))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    @AfterEach
    void tearDown() {
        if (this.vaguePage == null) {
            return;
        }
        given().when().delete("/api/admin/pages/" + this.vaguePage).then().statusCode(204);
        given().contentType(ContentType.JSON).body(this.footerBefore).when().put("/api/admin/menus/FOOTER").then().statusCode(200);
    }

    @Test
    void statementIsADraftWithItsBarriersInEasyLanguageAndInTheFooter() {
        this.pageWithBarrier();
        final String today = LocalDate.now(ZoneId.of("Europe/Berlin")).toString();
        // the barriers the check finds are there before anything is saved
        given().when().get(STATEMENT).then().statusCode(200).body("automatic.title", hasItem("Links ohne Aussage"));

        final Map<String, Object> statement = this.statement("PARTIAL");
        statement.put("barriers", List.of(Map.of("title", "Alte Elternbriefe als PDF", "description", "Die Briefe vor 2024 sind eingescannt.",
                "measure", "Wir stellen sie als Text auf die Seite.", "schedule", "Bis Ende 2026", "alternative", "Auf Anfrage per E-Mail")));
        final JsonPath saved = given().contentType(ContentType.JSON).body(statement).when().put(STATEMENT).then().statusCode(200)
                .body("statement.created", is(today)).body("statement.reviewed", is(today)).body("statement.pageId", notNullValue())
                .extract().jsonPath();
        final String pageId = saved.getString("statement.pageId");

        final JsonPath page = given().when().get("/api/admin/pages/" + pageId).then().statusCode(200)
                .body("status", is("DRAFT")).body("translations.de.title", is("Erklärung zur Barrierefreiheit"))
                .body("translations.'de-x-easy'.title", is("Erklärung zur Barrierefreiheit"))
                .extract().jsonPath();
        final String content = page.getString("content");
        assertThat(content).contains("Grundschule am Park &lt;Test&gt;", "WCAG", "teilweise barrierefrei",
                "Links ohne Aussage", "9.2.4.4", "Betroffen: Anmeldung", "Alte Elternbriefe als PDF", "Bis Ende 2026",
                "030 1234567", "barriere&#64;schule.example", "Diese Erklärung in Leichter Sprache", "barriere-frei")
                // the law and the complaints body of a public body: up to its people, on the page
                .doesNotContain("<Test>", "BIKTG Bln", "Schlichtungsstelle");
        // the barrier found automatically has no measure yet: the statement stays offline until that is filled in
        assertThat(page.getList("views.de.missing")).isNotEmpty();
        assertThat(content).contains("[[Was tun Sie, um die Barriere zu beheben?]]");
        // linked from every page, with a form to report barriers
        given().when().get("/api/admin/menus/FOOTER").then().body("pageId", hasItem(pageId));
        final List<Map<String, Object>> blocks = page.getList("content.blocks");
        final String formId = blocks.stream().filter(block -> "form".equals(block.get("type"))).findFirst()
                .map(block -> ((Map<?, ?>) block.get("data")).get("form").toString()).orElseThrow();
        given().when().get("/api/admin/forms/" + formId).then().statusCode(200)
                .body("name", is("Barriere melden")).body("recipientEmail", is("barriere@schule.example"));
        // one form, not one per step of making the page
        final List<String> reporting = given().when().get("/api/admin/forms").then().extract()
                .path("findAll { it.recipientEmail == 'barriere@schule.example' }.id");
        assertThat(reporting).containsExactly(formId);

        // the school writes its law into the scope and adds its complaints body — on the page itself
        final List<Map<String, Object>> edited = new ArrayList<>();
        for (final Map<String, Object> block : blocks) {
            if ("statement-scope".equals(block.get("id"))) {
                edited.add(Map.of("type", "text", "id", "statement-scope", "data", Map.of("text", Map.of("de",
                        "<p>Grundschule am Park</p><p>Die Erklärung verlangt das BIKTG Bln.</p>"))));
                continue;
            }
            edited.add(block);
            if ("statement-feedback".equals(block.get("id"))) {
                edited.add(Map.of("type", "text", "id", "own-enforcement", "data", Map.of("text", Map.of("de",
                        "<p>Landesbeauftragte für digitale Barrierefreiheit</p>"))));
            }
        }
        given().contentType(ContentType.JSON)
                .body(Map.of("translations", page.getMap("translations"), "content", Map.of("blocks", edited), "version", page.getInt("version")))
                .when().put("/api/admin/pages/" + pageId).then().statusCode(200);

        // brought up to date: the same page and form, the first date stays — and what the school wrote stays too
        statement.put("email", "neu@schule.example");
        given().contentType(ContentType.JSON).body(statement).when().put(STATEMENT).then().statusCode(200)
                .body("statement.pageId", is(pageId)).body("statement.created", is(today));
        final List<Map<String, Object>> updated = given().when().get("/api/admin/pages/" + pageId).then().extract().path("content.blocks");
        final List<Object> ids = updated.stream().map(block -> block.get("id")).toList();
        assertThat(updated.toString()).contains("Die Erklärung verlangt das BIKTG Bln.", "Landesbeauftragte für digitale Barrierefreiheit",
                "neu&#64;schule.example");
        assertThat(ids.indexOf("own-enforcement")).as("after the block it followed").isEqualTo(ids.indexOf("statement-feedback") + 1);
        given().when().get("/api/admin/forms/" + formId).then().body("recipientEmail", is("neu@schule.example"));

        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);

        // begun anew: nothing saved any more
        given().when().delete(STATEMENT).then().statusCode(204);
        given().when().get(STATEMENT).then().statusCode(200).body("statement", nullValue());
    }

    @Test
    void fullyAccessibleOnlyWithoutBarriersAndWithoutComplaintsBody() {
        this.pageWithBarrier();
        given().contentType(ContentType.JSON).body(this.statement("FULL")).when().put(STATEMENT)
                .then().statusCode(400).body("code", is("statement.fullWithBarriers"));

        final Map<String, Object> voluntary = this.statement("PARTIAL");
        voluntary.put("email", null);
        voluntary.put("phone", null);
        final String pageId = given().contentType(ContentType.JSON).body(voluntary).when().put(STATEMENT).then().statusCode(200)
                .extract().path("statement.pageId");
        final String content = given().when().get("/api/admin/pages/" + pageId).then().extract().path("content").toString();
        assertThat(content).contains("WCAG", "[[Telefonnummer]]", "[[E-Mail-Adresse]]")
                .doesNotContain("Schlichtungsstelle", "Durchsetzungsverfahren", "\"form\"");
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
    }

    @Test
    void aWebsiteWithItsOwnPageCalledBarrierefreiheitGetsTheStatementOnTheNextFreeAddress() {
        this.pageWithBarrier();
        final String own = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "barrierefreiheit", "title", "Barrierefreiheit"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final String pageId = given().contentType(ContentType.JSON).body(this.statement("PARTIAL")).when().put(STATEMENT).then().statusCode(200)
                .extract().path("statement.pageId");
        given().when().get("/api/admin/pages/" + pageId).then().statusCode(200).body("translations.de.slug", is("barrierefreiheit-2"));
        // brought up to date: the page keeps its address
        given().contentType(ContentType.JSON).body(this.statement("PARTIAL")).when().put(STATEMENT).then().statusCode(200)
                .body("statement.pageId", is(pageId));
        given().when().get("/api/admin/pages/" + pageId).then().body("translations.de.slug", is("barrierefreiheit-2"));

        final List<Map<String, Object>> blocks = given().when().get("/api/admin/pages/" + pageId).then().extract().path("content.blocks");
        final Object formId = blocks.stream().filter(block -> "form".equals(block.get("type"))).findFirst()
                .map(block -> ((Map<?, ?>) block.get("data")).get("form")).orElseThrow();
        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete("/api/admin/pages/" + own).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);
        given().when().delete(STATEMENT).then().statusCode(204);
    }

    @Test
    void aSavedFooterLinksTheStatementAsItsLegalPageNotTheFooterMenu() {
        this.pageWithBarrier();
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of())).when().put(FOOTER).then().statusCode(200);
        try {
            final String pageId = given().contentType(ContentType.JSON).body(this.statement("PARTIAL")).when().put(STATEMENT).then().statusCode(200)
                    .extract().path("statement.pageId");

            assertThat(TestSettings.get(FooterJson.DRAFT)).contains("\"" + FooterJson.STATEMENT + "\":\"" + pageId + "\"");
            given().when().get("/api/admin/menus/FOOTER").then().body("pageId", not(hasItem(pageId)));
            given().when().get("/api/admin/pages/" + pageId + "/in-footer").then().statusCode(200).body(is("true"));
            given().when().get("/api/admin/pages/" + this.vaguePage + "/in-footer").then().statusCode(200).body(is("false"));

            final List<Map<String, Object>> blocks = given().when().get("/api/admin/pages/" + pageId).then().extract().path("content.blocks");
            final Object formId = blocks.stream().filter(block -> "form".equals(block.get("type"))).findFirst()
                    .map(block -> ((Map<?, ?>) block.get("data")).get("form")).orElseThrow();
            given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
            given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);
            given().when().delete(STATEMENT).then().statusCode(204);
        } finally {
            TestSettings.remove(FooterJson.DRAFT);
            TestSettings.remove(FooterJson.PUBLISHED);
        }
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsWriteTheStatement() {
        given().when().get(STATEMENT).then().statusCode(403);
        given().when().delete(STATEMENT).then().statusCode(403);
        given().contentType(ContentType.JSON).body(this.statement("PARTIAL")).when().put(STATEMENT).then().statusCode(403);
    }

    private Map<String, Object> statement(final String status) {
        final Map<String, Object> statement = new HashMap<>();
        statement.put("organisation", "Grundschule am Park <Test>");
        statement.put("status", status);
        statement.put("contactName", "Frau Muster, Sekretariat");
        statement.put("phone", "030 1234567");
        statement.put("email", "barriere@schule.example");
        statement.put("barriers", List.of());
        return statement;
    }
}
