package de.cayu.cms.core.content.boundary;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import de.cayu.cms.core.audit.control.AuditEventRepository;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEvent;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

@QuarkusTest
class PageAdminResourceTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    AuditEventRepository auditEventRepository;

    @Test
    void createReturnsDraftWithDefaults() {
        this.create("neu-angelegt", "Neu angelegt")
                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("status", is("DRAFT"))
                .body("language", is("de"))
                .body("content.blocks.size()", is(0))
                .body("unpublishedChanges", is(false))
                .body("version", is(0));
    }

    @Test
    void getUnknownPageReturns404() {
        given().when().get(PAGES + "/0192f3c4-0000-7000-8000-000000000000").then().statusCode(404);
    }

    @Test
    void createRejectsInvalidSlug() {
        this.create("Mit Leerzeichen", "Kaputt").then().statusCode(400);
        this.create("-vorne", "Kaputt").then().statusCode(400);
        this.create("doppel--strich", "Kaputt").then().statusCode(400);
    }

    @Test
    void createRejectsMissingTitle() {
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "slug", "ohne-titel"))
                .when().post(PAGES)
                .then().statusCode(400);
    }

    @Test
    void createRejectsDuplicateSlug() {
        this.create("doppelt", "Erste").then().statusCode(201);
        this.create("doppelt", "Zweite").then().statusCode(409).body("code", is("page.slugTaken"));
    }

    @Test
    void sameSlugIsAllowedForPostAndPage() {
        this.create("aktuelles", "Seite").then().statusCode(201);
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "POST", "slug", "aktuelles", "title", "Beitrag"))
                .when().post(PAGES)
                .then().statusCode(201);
    }

    @Test
    void createRejectsInvalidContent() {
        this.createWithContent("inhalt-array", List.of()).then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-fremd", Map.of("blocks", List.of(), "script", "x"))
                .then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-ohne-typ", Map.of("blocks", List.of(Map.of("id", "b1"))))
                .then().statusCode(400).body("code", is("page.content.invalid"));
        this.createWithContent("inhalt-doppelte-id", Map.of("blocks", List.of(this.block("b1"), this.block("b1"))))
                .then().statusCode(400).body("code", is("page.content.duplicateBlockId"));
    }

    @Test
    void updateSavesDraftAndIncreasesVersion() {
        final String id = this.createdId("bearbeiten", "Vorher");

        this.update(id, "bearbeiten", "Nachher", 0)
                .then()
                .statusCode(200)
                .body("title", is("Nachher"))
                .body("content.blocks[0].id", is("b1"))
                .body("version", is(1));
    }

    @Test
    void updateWithOldVersionReturnsConflict() {
        final String id = this.createdId("konflikt", "Start");
        this.update(id, "konflikt", "Erster speichert", 0).then().statusCode(200);

        this.update(id, "konflikt", "Zweiter mit altem Stand", 0)
                .then().statusCode(409).body("code", is("versionConflict"));
    }

    @Test
    void updateRejectsSlugOfAnotherPage() {
        this.createdId("belegt", "Belegt");
        final String id = this.createdId("frei", "Frei");

        this.update(id, "belegt", "Frei", 0).then().statusCode(409).body("code", is("page.slugTaken"));
    }

    @Test
    void publishFreezesDraftUntilNextPublish() {
        final String id = this.createdId("veroeffentlichen", "Version 1");

        given().when().post(PAGES + "/" + id + "/publish")
                .then().statusCode(200)
                .body("status", is("PUBLISHED"))
                .body("publishedAt", notNullValue())
                .body("unpublishedChanges", is(false));

        final int version = given().when().get(PAGES + "/" + id).then().extract().path("version");
        this.update(id, "veroeffentlichen", "Version 2", version)
                .then().statusCode(200)
                .body("status", is("PUBLISHED"))
                .body("unpublishedChanges", is(true));

        given().when().post(PAGES + "/" + id + "/publish")
                .then().statusCode(200).body("unpublishedChanges", is(false));
    }

    @Test
    void unpublishKeepsDraft() {
        final String id = this.createdId("zurueckziehen", "Bleibt als Entwurf");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);

        given().when().post(PAGES + "/" + id + "/unpublish")
                .then().statusCode(200)
                .body("status", is("DRAFT"))
                .body("publishedAt", nullValue())
                .body("title", is("Bleibt als Entwurf"));
    }

    @Test
    void listFiltersByType() {
        this.createdId("liste-seite", "Liste Seite");
        given().contentType(ContentType.JSON)
                .body(Map.of("type", "POST", "slug", "liste-beitrag", "title", "Liste Beitrag"))
                .when().post(PAGES).then().statusCode(201);

        given().queryParam("type", "POST").when().get(PAGES)
                .then().statusCode(200)
                .body("slug", hasItem("liste-beitrag"))
                .body("slug", not(hasItem("liste-seite")))
                .body("[0]", not(hasKey("content")));
    }

    @Test
    void revisionsTrackEveryChangeAndRestoreBringsBackOldState() {
        final String id = this.createdId("versionen", "Original");
        this.update(id, "versionen", "Geändert", 0).then().statusCode(200);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);

        final JsonPath revisions = given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).extract().jsonPath();
        assertThat(revisions.getList("reason", String.class)).containsExactly("PUBLISHED", "SAVED", "SAVED");
        assertThat(revisions.getList("title", String.class)).containsExactly("Geändert", "Geändert", "Original");

        final String originalRevision = revisions.getString("[2].id");
        given().when().get(PAGES + "/" + id + "/revisions/" + originalRevision)
                .then().statusCode(200).body("content.blocks.size()", is(0));

        given().when().post(PAGES + "/" + id + "/revisions/" + originalRevision + "/restore")
                .then().statusCode(200)
                .body("title", is("Original"))
                .body("content.blocks.size()", is(0))
                .body("status", is("PUBLISHED"))
                .body("unpublishedChanges", is(true));

        given().when().get(PAGES + "/" + id + "/revisions")
                .then().statusCode(200).body("[0].reason", is("RESTORED"));
    }

    @Test
    void revisionOfAnotherPageIsNotFound() {
        final String first = this.createdId("fremd-eins", "Eins");
        final String second = this.createdId("fremd-zwei", "Zwei");
        final String revisionOfFirst = given().when().get(PAGES + "/" + first + "/revisions").then().extract().path("[0].id");

        given().when().post(PAGES + "/" + second + "/revisions/" + revisionOfFirst + "/restore").then().statusCode(404);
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
        this.update(id, "protokoll", "Protokoll 2", 0).then().statusCode(200);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        given().when().post(PAGES + "/" + id + "/unpublish").then().statusCode(200);
        given().when().delete(PAGES + "/" + id).then().statusCode(204);

        final List<AuditEvent> events = VertxContextSupport.subscribeAndAwait(
                () -> Panache.withSession(() -> this.auditEventRepository.findByEntity("Page", id)));
        assertThat(events).extracting(AuditEvent::getAction).containsExactly(
                AuditAction.DELETED, AuditAction.UNPUBLISHED, AuditAction.PUBLISHED, AuditAction.UPDATED, AuditAction.CREATED);
    }

    private io.restassured.response.Response create(final String slug, final String title) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "slug", slug, "title", title))
                .when().post(PAGES);
    }

    private io.restassured.response.Response createWithContent(final String slug, final Object content) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "slug", slug, "title", "Inhalt", "content", content))
                .when().post(PAGES);
    }

    private String createdId(final String slug, final String title) {
        return this.create(slug, title).then().statusCode(201).extract().path("id");
    }

    private io.restassured.response.Response update(final String id, final String slug, final String title, final int version) {
        return given().contentType(ContentType.JSON)
                .body(Map.of(
                        "slug", slug,
                        "language", "de",
                        "title", title,
                        "content", Map.of("blocks", List.of(this.block("b1"))),
                        "version", version))
                .when().put(PAGES + "/" + id);
    }

    private Map<String, Object> block(final String id) {
        return Map.of("type", "text", "id", id, "data", Map.of("html", "Hallo"));
    }
}
