package de.cayu.cms.core.content.boundary;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.audit.control.AuditEventRepository;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.audit.entity.AuditEvent;
import de.cayu.cms.core.publish.control.SitePaths;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class PageAdminResourceTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    AuditEventRepository auditEventRepository;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void createReturnsDraft() {
        this.create(Map.of("de", this.translation("neu-angelegt", "Neu angelegt")))
                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("status", is("DRAFT"))
                .body("translations.de.slug", is("neu-angelegt"))
                .body("translations.de.title", is("Neu angelegt"))
                .body("content.blocks.size()", is(0))
                .body("unpublishedChanges", is(false))
                .body("version", is(0));
    }

    @Test
    void pagesLinkingToAPageAreFoundBeforeItIsDeleted() {
        final String target = this.createdId("verweis-ziel", "Ziel");
        final String linking = this.createWithContent("verweis-quelle", Map.of("blocks", List.of(Map.of("type", "button", "id", "b1",
                "data", Map.of("label", Map.of("de", "Hin"), "link", "page:" + target)))))
                .then().statusCode(201).extract().path("id");
        this.createWithContent("verweis-andere", Map.of("blocks", List.of(Map.of("type", "button", "id", "b1",
                "data", Map.of("label", Map.of("de", "Anrufen"), "link", "tel:0301234")))))
                .then().statusCode(201);

        given().when().get(PAGES + "/" + target + "/linked-from").then().statusCode(200).body("", contains(linking));
        given().when().get(PAGES + "/" + linking + "/linked-from").then().statusCode(200).body("size()", is(0));
    }

    @Test
    void createWithLanguagesAndEasyLanguage() {
        this.create(Map.of(
                        "de", this.translation("leistungen", "Leistungen"),
                        "de-x-easy", this.translation(null, "Was wir machen"),
                        "en", this.translation("services", "Services")))
                .then()
                .statusCode(201)
                .body("translations.en.slug", is("services"))
                .body("translations.'de-x-easy'.title", is("Was wir machen"))
                .body("translations.'de-x-easy'.slug", nullValue());
    }

    @Test
    void createRejectsLanguageThatIsNotEnabled() {
        this.create(Map.of("de", this.translation("franz", "Franz"), "fr", this.translation("francais", "Français")))
                .then().statusCode(400).body("code", is("page.languageNotEnabled"));
    }

    @Test
    void easyLanguageRules() {
        this.create(Map.of("de", this.translation("leicht-slug", "A"), "de-x-easy", this.translation("eigener", "B")))
                .then().statusCode(400).body("code", is("page.easySlugNotAllowed"));
        this.create(Map.of("en", this.translation("only-easy", "A"), "de-x-easy", this.translation(null, "B")))
                .then().statusCode(400).body("code", is("page.easyWithoutLanguage"));
    }

    @Test
    void createRejectsMissingSlugForLanguage() {
        this.create(Map.of("de", this.translation(null, "Ohne Adresse")))
                .then().statusCode(400).body("code", is("page.slugMissing"));
    }

    @Test
    void getUnknownPageReturns404() {
        given().when().get(PAGES + "/0192f3c4-0000-7000-8000-000000000000").then().statusCode(404);
    }

    @Test
    void createRejectsInvalidInput() {
        this.create(Map.of("de", this.translation("Mit Leerzeichen", "Kaputt"))).then().statusCode(400);
        this.create(Map.of("de", this.translation("doppel--strich", "Kaputt"))).then().statusCode(400);
        this.create(Map.of("DE", this.translation("sprache-gross", "Kaputt"))).then().statusCode(400);
        this.create(Map.of()).then().statusCode(400);
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "ohne-titel"))))
                .when().post(PAGES)
                .then().statusCode(400);
    }

    @Test
    void createRejectsDuplicateSlugInSameLanguageOnly() {
        this.create(Map.of("de", this.translation("doppelt", "Erste"))).then().statusCode(201);
        this.create(Map.of("de", this.translation("doppelt", "Zweite")))
                .then().statusCode(409).body("code", is("page.slugTaken"));
        this.create(Map.of("de", this.translation("anders", "Dritte"), "en", this.translation("doppelt", "Third")))
                .then().statusCode(201);
    }

    @Test
    void sameSlugIsAllowedForPostAndPage() {
        this.create(Map.of("de", this.translation("aktuelles", "Seite"))).then().statusCode(201);
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "POST", "translations", Map.of("de", this.translation("aktuelles", "Beitrag"))))
                .when().post(PAGES)
                .then().statusCode(201);
    }

    @Test
    void languagesKeepTheirAddresses() {
        assertThat(SitePaths.reservedForPages()).contains("en", "pl", "leichte-sprache", "easy-read");
    }

    @Test
    void reservedSlugIsRejected() {
        // a section of the website (search), an address Caddy serves outside it (admin), a language (en) and its easy-language address (leichte-sprache)
        for (final String slug : SitePaths.reservedForPages()) {
            this.create(Map.of("de", this.translation(slug, "Reserviert")))
                    .then().statusCode(400).body("code", is("page.slugReserved"));
        }
    }

    @Test
    void createRejectsInvalidContent() {
        this.createWithContent("inhalt-array", List.of()).then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-fremd", Map.of("blocks", List.of(), "script", "x"))
                .then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-ohne-typ", Map.of("blocks", List.of(Map.of("id", "b1"))))
                .then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-show", Map.of("blocks", List.of(Map.of("type", "text", "id", "b1", "show", "nie"))))
                .then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-doppelte-id", Map.of("blocks", List.of(this.block("b1"), this.block("b1"))))
                .then().statusCode(400).body("code", is("page.content.duplicateBlockId"));
    }

    @Test
    void updateSavesDraftAndIncreasesVersion() {
        final String id = this.createdId("bearbeiten", "Vorher");

        this.update(id, Map.of("de", this.translation("bearbeiten", "Nachher")), 0)
                .then()
                .statusCode(200)
                .body("translations.de.title", is("Nachher"))
                .body("content.blocks[0].id", is("b1"))
                .body("version", is(1));
    }

    @Test
    void updateAddsAndRemovesLanguages() {
        final String id = this.createdId("sprachen-wechsel", "Sprachen");

        this.update(id, Map.of("de", this.translation("sprachen-wechsel", "Sprachen"),
                        "en", this.translation("languages-change", "Languages")), 0)
                .then().statusCode(200).body("translations", hasKey("en"));
        this.update(id, Map.of("en", this.translation("languages-change", "Languages")), 1)
                .then().statusCode(200).body("translations", not(hasKey("de")));
    }

    @Test
    void updateWithOldVersionReturnsConflict() {
        final String id = this.createdId("konflikt", "Start");
        this.update(id, Map.of("de", this.translation("konflikt", "Erster speichert")), 0).then().statusCode(200);

        this.update(id, Map.of("de", this.translation("konflikt", "Zweiter mit altem Stand")), 0)
                .then().statusCode(409).body("code", is("versionConflict"));
    }

    @Test
    void updateRejectsSlugOfAnotherPage() {
        this.createdId("belegt", "Belegt");
        final String id = this.createdId("frei", "Frei");

        this.update(id, Map.of("de", this.translation("belegt", "Frei")), 0)
                .then().statusCode(409).body("code", is("page.slugTaken"));
    }

    @Test
    void publishFreezesDraftUntilNextPublish() {
        final String id = this.createdId("veroeffentlichen", "Version 1");

        this.post(id, "publish")
                .then().statusCode(200)
                .body("status", is("PUBLISHED"))
                .body("publishedAt", notNullValue())
                .body("unpublishedChanges", is(false));

        this.update(id, Map.of("de", this.translation("veroeffentlichen", "Version 2")), this.version(id))
                .then().statusCode(200)
                .body("status", is("PUBLISHED"))
                .body("unpublishedChanges", is(true));

        this.post(id, "publish").then().statusCode(200).body("unpublishedChanges", is(false));
    }

    @Test
    void newLanguageAfterPublishCountsAsUnpublishedChange() {
        final String id = this.createdId("neue-sprache", "Neue Sprache");
        this.post(id, "publish").then().statusCode(200);

        this.update(id, Map.of("de", this.translation("neue-sprache", "Neue Sprache"),
                        "en", this.translation("new-language", "New language")), this.version(id))
                .then().statusCode(200).body("unpublishedChanges", is(true));
    }

    @Test
    void discardBringsBackWhatIsOnlineAndKeepsTheDroppedStateInTheVersions() {
        final String id = this.createdId("verwerfen", "Online");
        this.post(id, "publish").then().statusCode(200);
        this.update(id, Map.of("de", this.translation("verwerfen", "Getippt"), "en", this.translation("discard", "Typed")), this.version(id))
                .then().statusCode(200).body("unpublishedChanges", is(true));

        this.post(id, "discard").then().statusCode(200)
                .body("unpublishedChanges", is(false))
                .body("status", is("PUBLISHED"))
                .body("translations.de.title", is("Online"))
                // a view added since publishing is not online: it goes too
                .body("translations.en", nullValue())
                .body("content.blocks.size()", is(0));
        // the dropped state is in the versions, to bring back
        given().when().get(PAGES + "/" + id + "/revisions").then().statusCode(200).body("titles.de", hasItem("Getippt"));
        // nothing to drop: as it is
        this.post(id, "discard").then().statusCode(200).body("translations.de.title", is("Online"));
    }

    @Test
    void unpublishKeepsDraft() {
        final String id = this.createdId("zurueckziehen", "Bleibt als Entwurf");
        this.post(id, "publish").then().statusCode(200);

        this.post(id, "unpublish")
                .then().statusCode(200)
                .body("status", is("DRAFT"))
                .body("publishedAt", nullValue())
                .body("translations.de.title", is("Bleibt als Entwurf"));
    }

    @Test
    void listFiltersByType() {
        this.createdId("liste-seite", "Liste Seite");
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "POST", "translations", Map.of("de", this.translation("liste-beitrag", "Liste Beitrag"))))
                .when().post(PAGES).then().statusCode(201);

        given().queryParam("type", "POST").when().get(PAGES)
                .then().statusCode(200)
                .body("translations.de.slug", hasItem("liste-beitrag"))
                .body("translations.de.slug", not(hasItem("liste-seite")))
                .body("[0]", not(hasKey("content")));
    }

    @Test
    void revisionsTrackEveryChangeAndRestoreBringsBackOldState() {
        final String id = this.createdId("versionen", "Original");
        this.update(id, Map.of("de", this.translation("versionen", "Geändert"),
                "en", this.translation("versions", "Changed")), 0).then().statusCode(200);
        this.post(id, "publish").then().statusCode(200);

        final JsonPath revisions = given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).extract().jsonPath();
        assertThat(revisions.getList("reason", String.class)).containsExactly("PUBLISHED", "SAVED", "CREATED");
        assertThat(revisions.getList("titles.de", String.class)).containsExactly("Geändert", "Geändert", "Original");

        final String originalRevision = revisions.getString("[2].id");
        given().when().get(PAGES + "/" + id + "/revisions/" + originalRevision)
                .then().statusCode(200).body("content.blocks.size()", is(0)).body("translations", not(hasKey("en")));

        this.post(id, "revisions/" + originalRevision + "/restore")
                .then().statusCode(200)
                .body("translations.de.title", is("Original"))
                .body("translations", not(hasKey("en")))
                .body("content.blocks.size()", is(0))
                .body("status", is("PUBLISHED"))
                .body("unpublishedChanges", is(true));

        given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).body("[0].reason", is("RESTORED"));
    }

    @Test
    void savesShortlyAfterEachOtherGoIntoOneRevision() {
        final String id = this.createdId("autosave", "Original");
        this.update(id, Map.of("de", this.translation("autosave", "Getippt")), 0).then().statusCode(200);
        this.update(id, Map.of("de", this.translation("autosave", "Weiter getippt")), 1).then().statusCode(200);

        final JsonPath revisions = given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).extract().jsonPath();
        assertThat(revisions.getList("reason", String.class)).containsExactly("SAVED", "CREATED");
        assertThat(revisions.getList("titles.de", String.class)).containsExactly("Weiter getippt", "Original");
        assertThat(Instant.parse(revisions.getString("[0].dateModified")))
                .isAfter(Instant.parse(revisions.getString("[0].dateCreated")));

        // after publishing, the next save starts a new revision — the published state stays as it was
        this.post(id, "publish").then().statusCode(200);
        this.update(id, Map.of("de", this.translation("autosave", "Nach dem Veröffentlichen")), this.version(id))
                .then().statusCode(200);
        given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).body("reason", contains("SAVED", "PUBLISHED", "SAVED", "CREATED"));
    }

    @Test
    void revisionPreviewShowsTheEarlierState() {
        final String id = this.createdId("vorschau-alt", "Alte Fassung");
        final String created = given().when().get(PAGES + "/" + id + "/revisions").then().extract().path("[0].id");
        this.update(id, Map.of("de", this.translation("vorschau-alt", "Neue Fassung")), 0).then().statusCode(200);

        given().queryParam("view", "de").when().get(PAGES + "/" + id + "/revisions/" + created + "/preview")
                .then().statusCode(200)
                .body(containsString("Alte Fassung"))
                .body(not(containsString("Neue Fassung")));
        given().queryParam("view", "en").when().get(PAGES + "/" + id + "/revisions/" + created + "/preview")
                .then().statusCode(404);
    }

    @Test
    void websitePreviewShowsTheDraftAsVisitorsWillSeeIt() {
        // a card with a link but no link text of its own: the editor shows an empty field to type it, the website the card's title
        final Map<String, Object> card = Map.of("title", Map.of("de", "Vorsorge"), "link", "/kontakt/");
        final Map<String, Object> cards = Map.of("type", "cards", "id", "c1", "data", Map.of("items", List.of(card)));
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", this.translation("vorschau-website", "Vorschau")),
                        "content", Map.of("blocks", List.of(cards))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");

        given().queryParam("view", "de").when().get(PAGES + "/" + id + "/preview/website")
                .then().statusCode(200)
                .body(containsString("<a class=\"cayu-card__link\" href=\"/kontakt/\">Vorsorge</a>"))
                .body(not(containsString("data-cayu-")))
                .body(containsString("/api/admin/preview/assets/"));
        given().queryParam("view", "de").when().get(PAGES + "/" + id + "/preview")
                .then().statusCode(200).body(containsString("data-cayu-field"));
    }

    @Test
    void revisionOfAnotherPageIsNotFound() {
        final String first = this.createdId("fremd-eins", "Eins");
        final String second = this.createdId("fremd-zwei", "Zwei");
        final String revisionOfFirst = given().when().get(PAGES + "/" + first + "/revisions").then().extract().path("[0].id");

        this.post(second, "revisions/" + revisionOfFirst + "/restore").then().statusCode(404);
    }

    @Test
    void deleteRemovesPage() {
        final String id = this.createdId("loeschen", "Weg damit");

        given().when().delete(PAGES + "/" + id).then().statusCode(204);
        given().when().get(PAGES + "/" + id).then().statusCode(404);
    }

    @Test
    void everyChangeIsAudited() throws Throwable {
        final String id = this.createdId("protokoll", "Protokoll");
        this.update(id, Map.of("de", this.translation("protokoll", "Protokoll 2")), 0).then().statusCode(200);
        // the next save shortly after continues the same revision — not logged again
        this.update(id, Map.of("de", this.translation("protokoll", "Protokoll 3")), 1).then().statusCode(200);
        this.post(id, "publish").then().statusCode(200);
        this.post(id, "unpublish").then().statusCode(200);
        given().when().delete(PAGES + "/" + id).then().statusCode(204);

        final List<AuditEvent> events = VertxContextSupport.subscribeAndAwait(
                () -> Panache.withSession(() -> this.auditEventRepository.findByEntity(AuditEntity.PAGE, id)));
        assertThat(events).extracting(AuditEvent::getAction).containsExactly(
                AuditAction.DELETED, AuditAction.UNPUBLISHED, AuditAction.PUBLISHED, AuditAction.UPDATED, AuditAction.CREATED);
        // the name stays readable after deleting
        assertThat(events).extracting(AuditEvent::getLabel).containsExactly(
                "Protokoll 3", "Protokoll 3", "Protokoll 3", "Protokoll 2", "Protokoll");
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private Response create(final Map<String, ?> translations) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations))
                .when().post(PAGES);
    }

    private Response createWithContent(final String slug, final Object content) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", this.translation(slug, "Inhalt")), "content", content))
                .when().post(PAGES);
    }

    private String createdId(final String slug, final String title) {
        return this.create(Map.of("de", this.translation(slug, title))).then().statusCode(201).extract().path("id");
    }

    private Response update(final String id, final Map<String, ?> translations, final int version) {
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("translations", translations);
        body.put("content", Map.of("blocks", List.of(this.block("b1"))));
        body.put("version", version);
        return given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id);
    }

    private Response post(final String id, final String action) {
        return given().when().post(PAGES + "/" + id + "/" + action);
    }

    private int version(final String id) {
        return given().when().get(PAGES + "/" + id).then().extract().path("version");
    }

    private Map<String, Object> block(final String id) {
        return Map.of("type", "text", "id", id, "data", Map.of("text", Map.of("de", "Hallo")));
    }
}
