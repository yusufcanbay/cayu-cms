package de.cayu.cms.core.review;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.arc.ClientProxy;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.address.TestAddresses;
import de.cayu.cms.core.auth.control.UserService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.publish.control.SiteGenerationException;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.review.control.ReviewMail;
import de.cayu.cms.core.review.control.ReviewService;
import de.cayu.cms.core.review.control.ReviewSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * Four-eyes principle (ticket #8): with the switch on the editorial team hands a page in instead of publishing it, nothing live is left to
 * them; a reviewer publishes or refuses with a reason — not their own change. Mails go to the people's own addresses.
 */
@QuarkusTest
class ReviewTest {

    /** The person of the editorial team who changes the page (the request of the test signs in as them). */
    private static final String EDITOR = "00000008-0000-4000-8000-000000000001";
    /** A second person of the editorial team who may review. */
    private static final String REVIEWER = "00000008-0000-4000-8000-000000000002";
    private static final String EDITOR_MAIL = "redaktion@schule-muster.de";
    private static final String REVIEWER_MAIL = "freigabe@schule-muster.de";
    private static final String PAGES = "/api/admin/pages/";
    private static final String REVIEW = "/api/admin/review/pages/";
    private static final String LAUNCH = "/api/admin/site-templates/launch";
    private static final String VERSION = "/api/admin/site-version";
    private static final String CODE = "code";
    /** Keeps a page off the website: its heading has no text yet. */
    private static final Map<String, Object> HEADING_WITHOUT_TEXT = Map.of("type", "heading", "id", "b1", "data", Map.of("level", 2));
    private static final String POST_DATE = "postDate";
    private static final String MEDIA = "/api/admin/media/";
    private static final Map<String, Object> PICTURE_TEXTS = Map.of("fileName", "bild", "altTexts", Map.of("de", "Der Schulhof"));
    /** Side of the test picture in pixels: small, only its description matters. */
    private static final int PICTURE_SIDE = 20;

    @Inject
    ReviewSettings reviewSettings;

    @Inject
    ReviewService reviewService;

    @Inject
    ReviewMail reviewMail;

    @Inject
    UserService userService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    MockMailbox mailbox;

    @BeforeEach
    void setUp() throws Throwable {
        TestSettings.siteWithLanguages();
        this.person(EDITOR, "Freigabe Redaktion");
        this.person(REVIEWER, "Freigabe Prüfung");
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setMail(UUID.fromString(EDITOR), EDITOR_MAIL, null));
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setMail(UUID.fromString(REVIEWER), REVIEWER_MAIL, null));
        VertxContextSupport.subscribeAndAwait(() -> this.userService.setReviewer(UUID.fromString(REVIEWER), true, null));
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
        this.mailbox.clear();
    }

    @AfterEach
    void tearDown() throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
    }

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void editorHandsInAReviewerPublishesOrRefuses() throws Throwable {
        final String slug = "freigabe-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        final UUID page = UUID.fromString(id);

        // no publishing for the editorial team: hand it in
        given().when().post(PAGES + id + "/publish").then().statusCode(403).body(CODE, is("review.submitInstead"));
        given().when().get(REVIEW + id).then().statusCode(200).body("enabled", is(true)).body("mayPublish", is(false)).body("waiting", nullValue());
        given().when().post(REVIEW + id + "/submit").then().statusCode(200).body("waiting.by", is("Freigabe Redaktion"));
        given().when().get("/api/admin/review").then().statusCode(200).body("waiting", hasItem(id));
        // the reviewers hear of it, not the one who handed it in
        assertThat(this.mailbox.getMailsSentTo(REVIEWER_MAIL)).hasSize(1);
        assertThat(this.mailbox.getMailsSentTo(EDITOR_MAIL)).isEmpty();
        // refusing is for reviewers
        given().contentType(ContentType.JSON).body(Map.of("reason", "x")).when().post(REVIEW + id + "/reject").then().statusCode(403);

        // the one who changed it last does not hand their own change through, not even with the role
        final SecurityIdentity editorAsReviewer = identity(EDITOR, Role.EDITOR_NAME, Role.REVIEWER_NAME);
        assertThatThrownBy(() -> VertxContextSupport.subscribeAndAwait(() -> this.reviewService.requireMayPublish(editorAsReviewer, page)))
                .hasMessageContaining("Forbidden");
        final SecurityIdentity reviewer = identity(REVIEWER, Role.EDITOR_NAME, Role.REVIEWER_NAME);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewService.requireMayPublish(reviewer, page));

        // refused with a reason: shown at the page, mailed to who handed it in
        this.mailbox.clear();
        final ReviewService.Event refused = VertxContextSupport.subscribeAndAwait(() -> this.reviewService.reject(reviewer, page, "  Bitte das Datum prüfen.  "));
        VertxContextSupport.subscribeAndAwait(() -> this.reviewMail.rejected(refused));
        given().when().get(REVIEW + id).then().statusCode(200).body("waiting", nullValue())
                .body("rejected.reason", is("Bitte das Datum prüfen.")).body("rejected.by", is("Freigabe Prüfung"));
        final List<Mail> told = this.mailbox.getMailsSentTo(EDITOR_MAIL);
        assertThat(told).hasSize(1);
        assertThat(told.getFirst().getText()).contains("Bitte das Datum prüfen.").contains("/admin/pages/" + id);

        // handed in again: the refusal is over; published by the reviewer: nothing waits, who handed it in hears of it
        given().when().post(REVIEW + id + "/submit").then().statusCode(200).body("rejected", nullValue()).body("waiting", notNullValue());
        this.mailbox.clear();
        final ReviewService.Event published = VertxContextSupport.subscribeAndAwait(() -> this.reviewService.published(page));
        VertxContextSupport.subscribeAndAwait(() -> this.reviewMail.published(published));
        assertThat(this.mailbox.getMailsSentTo(EDITOR_MAIL)).hasSize(1);
        given().when().get(REVIEW + id).then().statusCode(200).body("waiting", nullValue()).body("rejected", nullValue());
        // nothing handed in: nobody to tell
        final ReviewService.Event nobody = VertxContextSupport.subscribeAndAwait(() -> this.reviewService.published(page));
        assertThat(nobody).isNull();

        // a draft may go, a page online not
        given().when().delete(PAGES + id).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void nothingLiveIsLeftToTheEditorialTeam() throws Throwable {
        final String slug = "freigabe-online-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        // online through someone else (the switch off for a moment, as an admin would)
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        given().when().post(PAGES + id + "/publish").then().statusCode(200);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));

        given().when().post(PAGES + id + "/unpublish").then().statusCode(403).body(CODE, is("review.liveReviewersOnly"));
        given().when().delete(PAGES + id).then().statusCode(403).body(CODE, is("review.liveReviewersOnly"));
        final Map<String, Object> page = given().when().get(PAGES + id).then().statusCode(200).extract().as(Map.class);
        final Object version = page.get("version");
        // a new address would be live at once; a new title is only the draft
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", slug + "-neu", "title", slug)), "content", page.get("content"),
                "version", version)).when().put(PAGES + id).then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("translations", Map.of("de", Map.of("slug", slug, "title", slug + " neu")), "content", page.get("content"),
                "version", version)).when().put(PAGES + id).then().statusCode(200);
        // handing in a page without changes: nothing to review — with one there is
        given().when().post(REVIEW + id + "/submit").then().statusCode(200);

        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        given().when().post(PAGES + id + "/unpublish").then().statusCode(200);
        given().when().delete(PAGES + id).then().statusCode(204);
    }

    /** The date of a post online shows on the website with the next build — so it waits for a reviewer; the date of a draft does not. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void theDateOfAPostOnlineIsLeftToReviewers() throws Throwable {
        final String slug = "freigabe-datum-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "POST", "translations", Map.of("de", Map.of("slug", slug, "title", slug))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        this.savedWithDate(id, "2026-11-02").statusCode(200).body(POST_DATE, is("2026-11-02"));

        this.publishedByOthers(id);
        this.savedWithDate(id, "2026-11-03").statusCode(403).body(CODE, is("review.liveReviewersOnly"));
        // the editor sends the date with every change: the same one is no change
        this.savedWithDate(id, "2026-11-02").statusCode(200);

        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        this.savedWithDate(id, "2026-11-03").statusCode(200).body(POST_DATE, is("2026-11-03"));
        given().when().delete(PAGES + id).then().statusCode(204);
    }

    /** An address is on the website as soon as it is saved: one that shows there waits for a reviewer, one prepared for a draft does not. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void anAddressOnTheWebsiteIsLeftToReviewers() throws Throwable {
        final TestAddresses kept = TestAddresses.none();
        try {
            // the first one is the main address, in the footer of every page at once
            this.newAddress("Hauptadresse").statusCode(403).body(CODE, is("review.liveReviewersOnly"));
            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
            final String main = this.newAddress("Hauptadresse").statusCode(201).extract().path("id");
            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
            this.renamedAddress(main, 403);
            given().when().delete(TestAddresses.ADDRESSES + "/" + main).then().statusCode(403);

            final String branch = this.newAddress("Zweigstelle").statusCode(201).extract().path("id");
            this.renamedAddress(branch, 200);
            final String page = this.pageShowing(branch);
            this.renamedAddress(branch, 200);
            this.publishedByOthers(page);
            this.renamedAddress(branch, 403);

            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
            given().when().delete(PAGES + page).then().statusCode(204);
            VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
            this.renamedAddress(branch, 200);
            // chosen in the footer online: on every page
            final String footer = "{\"blocks\": [{\"id\": \"f1\", \"type\": \"footer-contact\", \"data\": {\"address\": \"" + branch + "\"}}]}";
            TestSettings.whileSet(FooterJson.PUBLISHED, footer, () -> this.renamedAddress(branch, 403));
            given().when().delete(TestAddresses.ADDRESSES + "/" + branch).then().statusCode(204);
        } finally {
            kept.restore();
        }
    }

    /** Description and file name of a picture are on the website as soon as they are saved: one that shows there waits for a reviewer, any other does not. */
    @Test
    @TestSecurity(user = EDITOR, roles = Role.EDITOR_NAME)
    void aPictureOnTheWebsiteIsLeftToReviewers() throws Throwable {
        final String picture = this.newPicture();
        this.describedPicture(picture, 200);
        final String page = this.pageWith(Map.of("type", "image", "id", "i1", "data", Map.of("image", picture)));
        // only a draft shows it
        this.describedPicture(picture, 200);
        this.publishedByOthers(page);
        given().contentType(ContentType.JSON).body(PICTURE_TEXTS).when().put(MEDIA + picture).then().statusCode(403).body(CODE, is("review.liveReviewersOnly"));
        // the switch off: everybody of the editorial team
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        this.describedPicture(picture, 200);
        given().when().delete(PAGES + page).then().statusCode(204);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
        this.describedPicture(picture, 200);

        // no page shows it, but every page has it: the logo, or a picture in the footer online — one in the footer's draft is not there yet
        TestSettings.whileSet("design", "{\"logoId\": \"" + picture + "\"}", () -> this.describedPicture(picture, 403));
        final String footer = "{\"blocks\": [{\"id\": \"f1\", \"type\": \"footer-image\", \"data\": {\"image\": \"" + picture + "\"}}]}";
        TestSettings.whileSet(FooterJson.PUBLISHED, footer, () -> this.describedPicture(picture, 403));
        TestSettings.whileSet(FooterJson.DRAFT, footer, () -> this.describedPicture(picture, 200));
        given().when().delete(MEDIA + picture).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = REVIEWER, roles = {Role.EDITOR_NAME, Role.REVIEWER_NAME})
    void aReviewerDescribesAPictureOnTheWebsite() throws Throwable {
        final String picture = this.newPicture();
        TestSettings.whileSet("design", "{\"logoId\": \"" + picture + "\"}", () -> this.describedPicture(picture, 200));
        given().when().delete(MEDIA + picture).then().statusCode(204);
    }

    private String newPicture() throws IOException {
        return given().multiPart("file", "bild.jpg", TestImages.jpeg(TestImages.redBlue(PICTURE_SIDE, PICTURE_SIDE)))
                .when().post(MEDIA).then().statusCode(201).extract().path("id");
    }

    private void describedPicture(final String id, final int status) {
        given().contentType(ContentType.JSON).body(PICTURE_TEXTS).when().put(MEDIA + id).then().statusCode(status);
    }

    private ValidatableResponse newAddress(final String name) {
        return given().contentType(ContentType.JSON).body(Map.of("name", name)).when().post(TestAddresses.ADDRESSES).then();
    }

    private void renamedAddress(final String id, final int status) {
        given().contentType(ContentType.JSON).body(Map.of("name", "Neuer Name")).when().put(TestAddresses.ADDRESSES + "/" + id).then().statusCode(status);
    }

    /** A draft with a contact box that shows this address. */
    private String pageShowing(final String address) {
        return this.pageWith(Map.of("type", "contact-box", "id", "k1", "data", Map.of("address", address)));
    }

    /** A draft with this block. */
    private String pageWith(final Map<String, Object> block) {
        final String slug = "freigabe-block-" + UUID.randomUUID().toString().substring(0, 8);
        final Map<String, Object> translations = Map.of("de", Map.of("slug", slug, "title", slug));
        final Map<String, Object> page = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", translations))
                .when().post(PAGES).then().statusCode(201).extract().as(Map.class);
        given().contentType(ContentType.JSON).body(Map.of("translations", translations, "content", Map.of("blocks", List.of(block)), "version", page.get("version")))
                .when().put(PAGES + page.get("id")).then().statusCode(200);
        return String.valueOf(page.get("id"));
    }

    /** Online through someone else: the switch off for a moment, as an admin would. */
    private void publishedByOthers(final String page) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(false));
        given().when().post(PAGES + page + "/publish").then().statusCode(200);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewSettings.save(true));
    }

    /** The page as it is, with this date. */
    private ValidatableResponse savedWithDate(final String id, final String date) {
        final Map<String, Object> page = given().when().get(PAGES + id).then().statusCode(200).extract().as(Map.class);
        return given().contentType(ContentType.JSON).body(Map.of("translations", page.get("translations"), "content", page.get("content"), POST_DATE, date,
                "version", page.get("version"))).when().put(PAGES + id).then();
    }

    @Test
    @TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
    void adminSwitchesItAndSetsAddressesAndWhoMayReview() {
        given().contentType(ContentType.JSON).body(Map.of("enabled", false)).when().put("/api/admin/review/settings").then().statusCode(200).body("enabled", is(false));
        given().when().get("/api/admin/review/settings").then().statusCode(200).body("enabled", is(false));
        given().contentType(ContentType.JSON).body(Map.of("enabled", true)).when().put("/api/admin/review/settings").then().statusCode(200).body("enabled", is(true));

        final String users = "/api/admin/users/";
        given().contentType(ContentType.JSON).body(Map.of("address", "keine-adresse")).when().put(users + EDITOR + "/mail").then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("address", "")).when().put(users + EDITOR + "/mail").then().statusCode(200).body("mail", nullValue());
        given().contentType(ContentType.JSON).body(Map.of("address", EDITOR_MAIL)).when().put(users + EDITOR + "/mail").then().statusCode(200).body("mail", is(EDITOR_MAIL));
        given().contentType(ContentType.JSON).body(Map.of("reviewer", false)).when().put(users + REVIEWER + "/reviewer").then().statusCode(200).body("reviewer", is(false));
        given().contentType(ContentType.JSON).body(Map.of("reviewer", true)).when().put(users + REVIEWER + "/reviewer").then().statusCode(200).body("reviewer", is(true));

        // the admin token is nobody: it neither hands in nor refuses, and a page that does not wait cannot be refused
        final String unknown = UUID.randomUUID().toString();
        given().when().post(REVIEW + unknown + "/submit").then().statusCode(409).body(CODE, is("review.personOnly"));
        given().contentType(ContentType.JSON).body(Map.of("reason", "x")).when().post(REVIEW + unknown + "/reject").then().statusCode(409);
        given().when().get("/api/admin/review").then().statusCode(200).body("reviewer", is(true));
    }

    /** The page is published, only the website could not be made: the review is over all the same — but nobody is told yet that the page is online. */
    @Test
    @TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
    void aWebsiteThatCannotBeMadeLeavesNoReviewWaiting() throws Throwable {
        final String slug = "freigabe-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        final SecurityIdentity editor = identity(EDITOR, Role.EDITOR_NAME);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewService.submit(editor, UUID.fromString(id)));
        final SiteGenerator working = ClientProxy.unwrap(this.siteGenerator);
        try {
            QuarkusMock.installMockForType(new BrokenGenerator(), SiteGenerator.class);
            given().when().post(PAGES + id + "/publish").then().statusCode(500).body(CODE, is("site.generationFailed"));
        } finally {
            QuarkusMock.installMockForType(working, SiteGenerator.class);
        }
        given().when().get(PAGES + id).then().statusCode(200).body("status", is("PUBLISHED"));
        given().when().get(REVIEW + id).then().statusCode(200).body("waiting", nullValue());
        assertThat(this.mailbox.getMailsSentTo(EDITOR_MAIL)).isEmpty();
        given().when().delete(PAGES + id).then().statusCode(204);
    }

    /** The whole website put online at once is publishing, too: what goes online no longer waits, a page that still misses something does. */
    @Test
    @TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
    void puttingTheWebsiteOnlineEndsTheReviewsOfItsPages() throws Throwable {
        this.withoutPages();
        final String complete = this.handedIn("Willkommen");
        final String unfinished = this.handedIn("Unfertig", HEADING_WITHOUT_TEXT);
        final String refused = this.handedIn("Angebote");
        final SecurityIdentity reviewer = identity(REVIEWER, Role.EDITOR_NAME, Role.REVIEWER_NAME);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewService.reject(reviewer, UUID.fromString(refused), "Bitte prüfen."));

        given().when().post(LAUNCH).then().statusCode(200).body("published", is(2));

        given().when().get(REVIEW + complete).then().statusCode(200).body("waiting", nullValue());
        given().when().get(REVIEW + refused).then().statusCode(200).body("rejected", nullValue());
        given().when().get(PAGES + unfinished).then().statusCode(200).body("status", is("DRAFT"));
        given().when().get(REVIEW + unfinished).then().statusCode(200).body("waiting", notNullValue());
        // one mail, about the page that waited and is online now
        final List<Mail> told = this.mailbox.getMailsSentTo(EDITOR_MAIL);
        assertThat(told).hasSize(1);
        assertThat(told.getFirst().getText()).contains("/admin/pages/" + complete);
        this.withoutPages();
    }

    /** A new version of the website goes online the same way. */
    @Test
    @TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
    void aNewVersionGoingOnlineEndsTheReviewsOfItsPages() throws Throwable {
        given().when().post(VERSION).then().statusCode(200);
        final String id = this.handedIn("Neue Fassung");

        given().when().post(VERSION + "/online").then().statusCode(200).body("published", is(1));

        given().when().get(REVIEW + id).then().statusCode(200).body("waiting", nullValue());
        assertThat(this.mailbox.getMailsSentTo(EDITOR_MAIL)).hasSize(1);
        this.withoutPages();
    }

    /** Published, only the website could not be made: the review is over, but nobody is told that the page is online. */
    @Test
    @TestSecurity(user = "test-admin", roles = Role.ADMIN_NAME)
    void aWebsiteThatCannotBeMadeOnGoingOnlineTellsNobody() throws Throwable {
        this.withoutPages();
        final String id = this.handedIn("Willkommen");
        final SiteGenerator working = ClientProxy.unwrap(this.siteGenerator);
        try {
            QuarkusMock.installMockForType(new BrokenGenerator(), SiteGenerator.class);
            given().when().post(LAUNCH).then().statusCode(500).body(CODE, is("site.generationFailed"));
        } finally {
            QuarkusMock.installMockForType(working, SiteGenerator.class);
        }
        given().when().get(REVIEW + id).then().statusCode(200).body("waiting", nullValue());
        assertThat(this.mailbox.getMailsSentTo(EDITOR_MAIL)).isEmpty();
        this.withoutPages();
    }

    /** A draft with this title that the editorial team has handed in; returns its id. */
    private String handedIn(final String title, final Object... blocks) throws Throwable {
        final String slug = "freigabe-" + UUID.randomUUID().toString().substring(0, 8);
        final String id = given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", title)),
                        "content", Map.of("blocks", List.of(blocks))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        final SecurityIdentity editor = identity(EDITOR, Role.EDITOR_NAME);
        VertxContextSupport.subscribeAndAwait(() -> this.reviewService.submit(editor, UUID.fromString(id)));
        return id;
    }

    /** Putting the website online takes every page: none of another test may be left. */
    private void withoutPages() {
        final List<String> pages = given().when().get("/api/admin/pages").then().statusCode(200).extract().path("id");
        pages.forEach(id -> given().when().delete(PAGES + id).then().statusCode(204));
    }

    /** A disk that is full: the website cannot be written. */
    static class BrokenGenerator extends SiteGenerator {

        @Override
        public Uni<Void> generate() {
            return Uni.createFrom().failure(new SiteGenerationException(new IOException("no space left")));
        }
    }

    @Test
    void aLongReasonIsCutForTheLog() {
        // the log keeps 200 characters of a label: title and reason, cut with an ellipsis
        final int tooLong = 300;
        final String label = ReviewService.shortLabel("Titel", "x".repeat(tooLong));
        assertThat(label).hasSize(ReviewService.MAX_LABEL).endsWith("…");
        assertThat(ReviewService.shortLabel("Titel", "kurz")).isEqualTo("Titel: kurz");
    }

    private static SecurityIdentity identity(final String user, final String... roles) {
        final QuarkusSecurityIdentity.Builder builder = QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal(user));
        for (final String role : roles) {
            builder.addRole(role);
        }
        return builder.build();
    }

    /** A person of the editorial team with a fixed id (the admin makes ids itself) — once per database. */
    private void person(final String id, final String name) throws Throwable {
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.createNativeQuery("INSERT INTO app_user (id, name) VALUES (CAST(?1 AS uuid), ?2) ON CONFLICT DO NOTHING")
                        .setParameter(1, id).setParameter(2, name).executeUpdate()
                        .flatMap(_ -> session.createNativeQuery("INSERT INTO user_role (user_id, role) VALUES (CAST(?1 AS uuid), 'EDITOR') ON CONFLICT DO NOTHING")
                                .setParameter(1, id).executeUpdate()))));
    }
}
