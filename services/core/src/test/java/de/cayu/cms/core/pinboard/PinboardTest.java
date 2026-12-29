package de.cayu.cms.core.pinboard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.review.control.ReviewSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/** The pinboard (ticket #55): notes with their limits and rights, and the block that shows them on the website — all, or only the latest three. */
@QuarkusTest
class PinboardTest {

    private static final String NOTES = "/api/admin/pinboard-notes/";
    private static final String PAGES = "/api/admin/pages/";
    private static final String MEDIA = "/api/admin/media/";
    private static final String CODE = "code";
    private static final String DRAFT = "DRAFT";
    private static final String PUBLISHED = "PUBLISHED";
    /** An editor of this test: a plain id as the name, as a signed-in person has (RoleAugmentor) — fixed, an annotation needs a constant. */
    private static final String EDITOR = "00000055-0000-4000-8000-000000000001";
    private static final String AREA_EDITOR = "00000055-0000-4000-8000-000000000002";
    /** Longest title and text (PinboardText). */
    private static final int MAX_TITLE = 120;
    private static final int MAX_TEXT = 300;
    /** "The latest": so many notes at most (PinboardNotes.LATEST_COUNT). */
    private static final int LATEST = 3;
    /** Days a note of these tests hangs — any number, it is not over while the test runs. */
    private static final int DAYS_AHEAD = 10;
    /** Size of an uploaded test image (pixels) — small, the content does not matter. */
    private static final int IMAGE_SIZE = 20;
    private static final String NONE_TEXT = "Zurzeit gibt es keine Aushänge";
    /** Every note on the website starts with this. */
    private static final String NOTE_MARK = "cayu-pinboard__note\"";

    @Inject
    SiteClock siteClock;

    @Inject
    SiteConfig siteConfig;

    @Inject
    UserService userService;

    @Inject
    ReviewSettings reviewSettings;

    @Inject
    PageService pageService;

    @BeforeEach
    void emptyPinboard() throws Throwable {
        TestSettings.siteWithLanguages();
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("DELETE FROM pinboard_note").executeUpdate())));
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void aNoteWithEveryPartAndWithout() throws IOException {
        final String image = this.image();
        final Map<String, Object> note = this.note("Pullover gefunden", PUBLISHED);
        note.put("texts", Map.of("de", text(" Pullover gefunden ", "Blau.\nGröße 128."), "en", text("Jumper found", "Blue.")));
        note.put("imageId", image);
        note.put("link", " https://example.org ");
        final String id = this.created(note).body("texts.de.title", is("Pullover gefunden")).body("texts.de.text", is("Blau.\nGröße 128."))
                .body("texts.en.title", is("Jumper found")).body("imageId", is(image)).body("link", is("https://example.org")).extract().path("id");

        // a picture on the pinboard is in use: not deleted
        given().when().delete(MEDIA + image).then().statusCode(409);

        // another picture and another link instead: the first picture is free again
        final String other = this.image();
        note.put("imageId", other);
        note.put("link", "tel:+49301234");
        this.changed(id, note).statusCode(200);
        given().when().get(NOTES).then().body("[0].imageId", is(other)).body("[0].link", is("tel:+49301234"));
        given().when().delete(MEDIA + image).then().statusCode(204);

        // everything optional taken away again, the English texts too
        this.changed(id, this.note("Pullover", DRAFT)).statusCode(200).body("imageId", nullValue()).body("link", nullValue()).body("texts.en", nullValue())
                .body("status", is(DRAFT));
        given().when().get(NOTES).then().statusCode(200).body("size()", is(1)).body("[0].texts.de.title", is("Pullover")).body("[0].imageId", nullValue())
                .body("[0].link", nullValue());
        given().when().delete(MEDIA + other).then().statusCode(204);

        given().when().delete(NOTES + id).then().statusCode(204);
        given().when().delete(NOTES + id).then().statusCode(404);
        this.changed(id, note).statusCode(not(200));
        given().when().get(NOTES).then().body("size()", is(0));
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void limitsOfTitleTextAndLastDay() {
        final Map<String, Object> longest = this.note("x", DRAFT);
        longest.put("texts", Map.of("de", text("t".repeat(MAX_TITLE), "x".repeat(MAX_TEXT))));
        longest.put("visibleUntil", this.siteClock.today().toString());
        this.created(longest);

        this.refused(Map.of("texts", Map.of("de", text("t".repeat(MAX_TITLE + 1), "x"))), null);
        this.refused(Map.of("texts", Map.of("de", text("t", "x".repeat(MAX_TEXT + 1)))), null);
        this.refused(Map.of("texts", Map.of("de", text("t", " "))), null);
        this.refused(Map.of("texts", Map.of("de", text(" ", "x"))), null);
        this.refused(Map.of("texts", Map.of()), null);
        this.refused(Map.of("visibleUntil", this.siteClock.today().minusDays(1).toString()), "pinboard.untilPast");
        this.refused(Map.of("link", "javascript:alert(1)"), "pinboard.linkUnsafe");
        this.refused(Map.of("imageId", UUID.randomUUID().toString()), "pinboard.imageUnknown");
        final Map<String, Object> withoutDay = this.note("Ohne Tag", DRAFT);
        withoutDay.remove("visibleUntil");
        given().contentType(ContentType.JSON).body(withoutDay).when().post(NOTES).then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void aFileThatIsNoPictureIsNoPictureOfANote() {
        final String pdf = given().multiPart("file", "liste.pdf", "%PDF-1.4\n%%EOF".getBytes(), "application/pdf").when().post(MEDIA).then().statusCode(201)
                .extract().path("id");
        this.refused(Map.of("imageId", pdf), "pinboard.imageUnknown");
        given().when().delete(MEDIA + pdf).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void theBlockShowsAllOrTheLatestThreeAndTheLastDayStillCounts() throws Throwable {
        final String all = this.pageWith("alle", Map.of("shown", "all"));
        final String latest = this.pageWith("neueste", Map.of("shown", "latest"));
        try {
            // nothing up: the page of all says so, on the other the block is gone
            assertThat(this.read("alle")).contains(NONE_TEXT);
            assertThat(this.read("neueste")).doesNotContain(NONE_TEXT, "cayu-pinboard");

            final List<String> ids = new ArrayList<>();
            for (int number = 1; number <= LATEST; number++) {
                ids.add(this.created(this.note("Zettel " + number, PUBLISHED)).extract().path("id"));
            }
            assertThat(this.read("neueste").split(NOTE_MARK, -1)).hasSize(LATEST + 1);
            ids.add(this.created(this.note("Zettel " + (LATEST + 1), PUBLISHED)).extract().path("id"));
            this.created(this.note("Noch Entwurf", DRAFT));

            // the newest first; one more than the latest: the oldest is only on the page of all; drafts nowhere
            assertThat(this.read("alle")).containsSubsequence("Zettel 4", "Zettel 3", "Zettel 2", "Zettel 1").doesNotContain("Noch Entwurf", NONE_TEXT, "data-cayu");
            assertThat(this.read("neueste")).containsSubsequence("Zettel 4", "Zettel 3", "Zettel 2").doesNotContain("Zettel 1");
            assertThat(this.read("neueste").split(NOTE_MARK, -1)).hasSize(LATEST + 1);

            // the first one: today is its last day — then it was yesterday
            this.lastDay(ids.getFirst(), this.siteClock.today());
            assertThat(this.rebuilt("alle")).contains("Zettel 1", "datetime=\"" + this.siteClock.today() + "\"");
            this.lastDay(ids.getFirst(), this.siteClock.today().minusDays(1));
            assertThat(this.rebuilt("alle")).contains("Zettel 2").doesNotContain("Zettel 1");
            given().when().get(NOTES).then().body("id", hasItem(ids.getFirst()));

            // put up again: the newest now, also among the latest
            this.changed(ids.getFirst(), this.note("Zettel 1", PUBLISHED)).statusCode(200);
            assertThat(this.read("neueste")).containsSubsequence("Zettel 1", "Zettel 4", "Zettel 3").doesNotContain("Zettel 2");
            // only a text corrected: it keeps its place
            this.changed(ids.getLast(), this.note("Zettel 4 neu", PUBLISHED)).statusCode(200);
            assertThat(this.read("neueste")).containsSubsequence("Zettel 1", "Zettel 4 neu", "Zettel 3");
        } finally {
            given().when().delete(PAGES + all).then().statusCode(204);
            given().when().delete(PAGES + latest).then().statusCode(204);
        }
    }

    @Test
    @TestSecurity(user = "admin", roles = Role.ADMIN_NAME)
    void aNoteWithPictureLinkAndLanguagesAndTheDraftInTheEditor() throws IOException {
        final String image = this.image();
        final String page = this.pageWith("brett", Map.of("shown", "all", "heading", Map.of("de", "Schwarzes Brett")));
        try {
            final Map<String, Object> note = this.note("Pullover <b>gefunden</b>", PUBLISHED);
            note.put("texts", Map.of("de", text("Pullover <b>gefunden</b>", "Blau."), "en", text("Jumper found", "Blue.")));
            note.put("imageId", image);
            note.put("link", "page:" + page);
            final String id = this.created(note).extract().path("id");
            final String draft = this.created(this.note("Noch Entwurf", DRAFT)).extract().path("id");

            // typed as text, shown as text; the link names its note and leads to the page
            assertThat(this.read("brett")).contains("Schwarzes Brett", "Pullover &lt;b&gt;gefunden&lt;/b&gt;", "Blau.", "<img class=\"cayu-card__image\"", "href=\"/brett/\"",
                    "<h3 class=\"cayu-card__title\">").doesNotContain("Noch Entwurf", "Jumper");
            final String preview = given().when().get(PAGES + page + "/preview?view=de").then().statusCode(200).extract().asString();
            assertThat(preview).contains("data-cayu-pinboard-note=\"" + id + "\"", "data-cayu-pinboard-note=\"" + draft + "\"", "data-cayu-pinboard-note-add");
            assertThat(preview).containsOnlyOnce("cayu-pinboard__note--draft").containsSubsequence("cayu-pinboard__note--draft", "Noch Entwurf");
        } finally {
            given().when().delete(PAGES + page).then().statusCode(204);
            this.emptiedByApi();
            given().when().delete(MEDIA + image).then().statusCode(204);
        }
    }

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void withTheFourEyesPrincipleTheEditorialTeamMakesDraftsOnly() throws Throwable {
        this.person(EDITOR);
        final String online = this.created(this.note("Schon online", PUBLISHED)).extract().path("id");
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
        try {
            final String refused = "review.liveReviewersOnly";
            given().contentType(ContentType.JSON).body(this.note("Neu", PUBLISHED)).when().post(NOTES).then().statusCode(403).body(CODE, is(refused));
            // one online: neither changed, taken off nor deleted
            this.changed(online, this.note("Anders", DRAFT)).statusCode(403).body(CODE, is(refused));
            given().when().delete(NOTES + online).then().statusCode(403).body(CODE, is(refused));
            final String draft = this.created(this.note("Entwurf", DRAFT)).extract().path("id");
            this.changed(draft, this.note("Entwurf", PUBLISHED)).statusCode(403);
            this.changed(draft, this.note("Entwurf 2", DRAFT)).statusCode(200);
            given().when().delete(NOTES + draft).then().statusCode(204);
            given().when().get(NOTES).then().body("size()", is(1)).body("[0].texts.de.title", is("Schon online"));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        }
    }

    @Test
    @TestSecurity(user = AREA_EDITOR, roles = Role.EDITOR_NAME)
    void editorsWithAnAreaHaveNoPinboard() throws Throwable {
        this.person(AREA_EDITOR);
        final String id = this.created(this.note("Von allen", DRAFT)).extract().path("id");
        final UUID page = this.anyPage();
        final UUID editor = UUID.fromString(AREA_EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(page), null));
        try {
            final String refused = "area.wholeSiteOnly";
            given().when().get(NOTES).then().statusCode(403).body(CODE, is(refused));
            given().contentType(ContentType.JSON).body(this.note("Neu", DRAFT)).when().post(NOTES).then().statusCode(403).body(CODE, is(refused));
            this.changed(id, this.note("Anders", DRAFT)).statusCode(403).body(CODE, is(refused));
            given().when().delete(NOTES + id).then().statusCode(403).body(CODE, is(refused));
        } finally {
            VertxContextSupport.subscribeAndAwait(() -> this.userService.setAreas(editor, Set.of(), null));
        }
    }

    private static Map<String, String> text(final String title, final String text) {
        return Map.of("title", title, "text", text);
    }

    private Map<String, Object> note(final String title, final String status) {
        final Map<String, Object> note = new HashMap<>();
        note.put("visibleUntil", this.siteClock.today().plusDays(DAYS_AHEAD).toString());
        note.put("texts", Map.of("de", text(title, "Bitte im Büro melden.")));
        note.put("status", status);
        return note;
    }

    private ValidatableResponse created(final Map<String, Object> note) {
        return given().contentType(ContentType.JSON).body(note).when().post(NOTES).then().statusCode(201);
    }

    private ValidatableResponse changed(final String id, final Map<String, Object> note) {
        return given().contentType(ContentType.JSON).body(note).when().put(NOTES + id).then();
    }

    /** A note with these parts is refused — with this code, or (null) already by the validation of the request. */
    private void refused(final Map<String, Object> parts, final String code) {
        final Map<String, Object> note = this.note("Abgelehnt", DRAFT);
        note.putAll(parts);
        final ValidatableResponse answer = given().contentType(ContentType.JSON).body(note).when().post(NOTES).then().statusCode(400);
        if (code != null) {
            answer.body(CODE, is(code));
        }
    }

    private String image() throws IOException {
        final byte[] picture = TestImages.jpeg(TestImages.redBlue(IMAGE_SIZE, IMAGE_SIZE));
        return given().multiPart("file", "pullover.jpg", picture).when().post(MEDIA).then().statusCode(201).extract().path("id");
    }

    /** A page online with only a pinboard block. */
    private String pageWith(final String slug, final Map<String, Object> data) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", "Aushang")),
                        "content", Map.of("blocks", List.of(Map.of("type", "pinboard", "id", "p1", "data", data)))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + id + "/publish").then().statusCode(200);
        return id;
    }

    private String read(final String slug) throws IOException {
        final Path file = this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html");
        return Files.readString(file);
    }

    /** The website made anew, as every night — a draft made and deleted does it. */
    private String rebuilt(final String slug) throws IOException {
        final String id = this.created(this.note("Anstoß", DRAFT)).extract().path("id");
        given().when().delete(NOTES + id).then().statusCode(204);
        return this.read(slug);
    }

    private void emptiedByApi() {
        final List<String> ids = given().when().get(NOTES).then().extract().path("id");
        ids.forEach(id -> given().when().delete(NOTES + id).then().statusCode(204));
    }

    /** The last day set past the rules: the time goes by, a request cannot say a day that is over. */
    private void lastDay(final String id, final LocalDate day) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("UPDATE pinboard_note SET visible_until = ?1 WHERE id = CAST(?2 AS uuid)")
                        .setParameter(1, day).setParameter(2, id).executeUpdate())));
    }

    private UUID anyPage() throws Throwable {
        final String unique = "aushang-bereich-" + UUID.randomUUID();
        final PageCreateDto dto = new PageCreateDto(PageType.PAGE, Map.of("de", new TranslationDto(unique, unique, null)), null, null, null);
        final PageDto page = VertxContextSupport.subscribeAndAwait(() -> this.pageService.create(dto));
        return page.id();
    }

    private void person(final String id) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO app_user (id, name) VALUES (CAST(?1 AS uuid), 'Aushang Redaktion') ON CONFLICT DO NOTHING")
                        .setParameter(1, id).executeUpdate()
                        .flatMap(_ -> session.createNativeQuery("INSERT INTO user_role (user_id, role) VALUES (CAST(?1 AS uuid), 'EDITOR') ON CONFLICT DO NOTHING")
                                .setParameter(1, id).executeUpdate()))));
    }
}
