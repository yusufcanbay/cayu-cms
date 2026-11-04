package de.cayu.cms.core.accessibility;

import java.time.LocalDate;
import java.time.ZoneId;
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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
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
    void berlinSchoolGetsItsStatementAsADraftWithItsBarriersInEasyLanguageAndInTheFooter() {
        this.pageWithBarrier();
        final String today = LocalDate.now(ZoneId.of("Europe/Berlin")).toString();
        // the barriers the check finds are there before anything is saved
        given().when().get(STATEMENT).then().statusCode(200).body("automatic.title", hasItem("Links ohne Aussage"));

        final Map<String, Object> statement = this.statement("berlin", "PARTIAL");
        statement.put("school", true);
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
        assertThat(content).contains("Grundschule am Park &lt;Test&gt;", "BIKTG Bln", "teilweise barrierefrei",
                "Links ohne Aussage", "9.2.4.4", "Betroffen: Anmeldung", "Alte Elternbriefe als PDF", "Bis Ende 2026",
                "§ 4 Absatz 5 BIKTG Bln", "030 1234567", "barriere&#64;schule.example", "Landesbeauftragte für digitale Barrierefreiheit",
                "Diese Erklärung in Leichter Sprache", "barriere-frei")
                .doesNotContain("<Test>");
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

        // brought up to date: the same page and form, the first date stays
        statement.put("jurisdiction", "federal");
        statement.put("email", "neu@schule.example");
        given().contentType(ContentType.JSON).body(statement).when().put(STATEMENT).then().statusCode(200)
                .body("statement.pageId", is(pageId)).body("statement.created", is(today)).body("statement.jurisdiction", is("federal"));
        final String federal = given().when().get("/api/admin/pages/" + pageId).then().extract().path("content").toString();
        assertThat(federal).contains("Behindertengleichstellungsgesetz", "Mauerstraße 53").doesNotContain("BIKTG Bln");
        given().when().get("/api/admin/forms/" + formId).then().body("recipientEmail", is("neu@schule.example"));

        given().when().delete("/api/admin/pages/" + pageId).then().statusCode(204);
        given().when().delete("/api/admin/forms/" + formId).then().statusCode(204);

        // begun anew: nothing saved any more
        given().when().delete(STATEMENT).then().statusCode(204);
        given().when().get(STATEMENT).then().statusCode(200).body("statement", nullValue());
    }

    @Test
    void fullyAccessibleOnlyWithoutBarriersAndVoluntaryWithoutComplaintsBody() {
        this.pageWithBarrier();
        given().contentType(ContentType.JSON).body(this.statement("voluntary", "FULL")).when().put(STATEMENT)
                .then().statusCode(400).body("code", is("statement.fullWithBarriers"));

        final Map<String, Object> voluntary = this.statement("voluntary", "PARTIAL");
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
    void aLawTheCountryDoesNotKnowIsRefused() {
        given().contentType(ContentType.JSON).body(this.statement("bayern", "PARTIAL")).when().put(STATEMENT).then().statusCode(400)
                .body("code", is("statement.unknownJurisdiction"));
    }

    @Test
    @TestSecurity(user = "test-editor", roles = "EDITOR")
    void onlyAdminsWriteTheStatement() {
        given().when().get(STATEMENT).then().statusCode(403);
        given().when().delete(STATEMENT).then().statusCode(403);
        given().contentType(ContentType.JSON).body(this.statement("federal", "PARTIAL")).when().put(STATEMENT).then().statusCode(403);
    }

    private Map<String, Object> statement(final String jurisdiction, final String status) {
        final Map<String, Object> statement = new HashMap<>();
        statement.put("jurisdiction", jurisdiction);
        statement.put("organisation", "Grundschule am Park <Test>");
        statement.put("status", status);
        statement.put("contactName", "Frau Muster, Sekretariat");
        statement.put("phone", "030 1234567");
        statement.put("email", "barriere@schule.example");
        statement.put("school", false);
        statement.put("barriers", List.of());
        return statement;
    }
}
