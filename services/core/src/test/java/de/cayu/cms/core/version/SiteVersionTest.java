package de.cayu.cms.core.version;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.area.control.Area;
import de.cayu.cms.core.area.control.AreaService;
import de.cayu.cms.core.auth.entity.Role;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.FrameSettings;
import de.cayu.cms.core.publish.control.SiteBuilds;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.version.control.ParkedSite;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
class SiteVersionTest {

    private static final String VERSION = "/api/admin/site-version";

    private static final String USERS = "/api/admin/users/";

    @Inject
    AreaService areaService;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteBuilds siteBuilds;

    /** The website of the other tests — the versions replace it, so it is brought back afterwards. */
    private byte[] before;

    @BeforeEach
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void keepTheWebsite() {
        TestSettings.siteWithLanguages();
        this.before = given().when().get("/api/admin/export?revisions=true").then().statusCode(200).extract().asByteArray();
    }

    @AfterEach
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void bringTheWebsiteBack() {
        try {
            final boolean started = given().when().get(VERSION).then().statusCode(200).extract().path("started");
            if (started) {
                this.back("Aufgeräumt").statusCode(200);
            }
            given().multiPart("file", "export.zip", this.before, "application/zip").when().post("/api/admin/import/cayu").then().statusCode(200);
        } finally {
            this.templatesRemoved();
        }
    }

    /** An entry without its time (written by hand, damaged): no time in the answer — not the word "null", which the admin would show as a date. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aNewVersionWithoutItsTimeHasNoneInTheAnswer() {
        TestSettings.put(ParkedSite.KEY, "{\"forms\": [], \"site\": {}}");
        try {
            given().when().get(VERSION).then().statusCode(200).body("started", is(true)).body("since", nullValue());
        } finally {
            TestSettings.remove(ParkedSite.KEY);
        }
    }

    /** The new versions put aside became own templates — the other tests count those. */
    private void templatesRemoved() {
        final List<String> made = given().when().get("/api/admin/site-templates").then().statusCode(200)
                .extract().path("templates.findAll { it.own && it.name in ['Neue Fassung zum Ausprobieren', 'Aufgeräumt'] }.key");
        made.forEach(key -> given().when().delete("/api/admin/site-templates/" + key).then().statusCode(204));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theWebsiteOnlineStaysOutsideWhileANewVersionIsTriedThenComesBack() throws Exception {
        final String formId = this.form("Kontakt alt");
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Süd", "recipientEmail", "sued@example.org"))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201);
        final String oldPage = this.publishedPage("alte-seite", "Alte Seite");
        assertThat(this.outside("alte-seite")).exists();

        given().when().post(VERSION).then().statusCode(200).body("started", is(true));
        given().when().post(VERSION).then().statusCode(409).body("code", is("version.started"));

        // the admin starts empty, the old forms are kept apart …
        given().when().get("/api/admin/pages/" + oldPage).then().statusCode(404);
        given().when().get("/api/admin/forms").then().statusCode(200).body("id", not(hasItem(formId)));
        given().when().get("/api/admin/site-templates").then().statusCode(200).body("available", is(true));
        // … but outside nothing changes: the old page stays, its form still takes answers, a page of the new version is not written
        final String newPage = this.publishedPage("neue-seite", "Neue Seite");
        assertThat(this.outside("alte-seite")).exists();
        assertThat(this.outside("neue-seite")).doesNotExist();
        this.answer(formId).then().statusCode(303).header("Location", endsWith("/sent/"));
        // built all the same, only not written: the state of the server still says whether the website can be built (an update relies on it)
        final Instant builtBefore = this.siteBuilds.last().succeededAt();
        given().when().post("/api/admin/site/generate").then().statusCode(204);
        assertThat(this.siteBuilds.last().succeededAt()).isAfter(builtBefore);
        assertThat(this.outside("neue-seite")).doesNotExist();
        // an import now would not fit the website kept for going back
        given().multiPart("file", "export.zip", this.before, "application/zip").when().post("/api/admin/import/cayu").then().statusCode(409);

        // back: the new version kept as a template, the old website as it was, under its ids
        this.back("Neue Fassung zum Ausprobieren").statusCode(200).body("started", is(false));
        given().when().get("/api/admin/pages/" + oldPage).then().statusCode(200).body("status", is("PUBLISHED"));
        given().when().get("/api/admin/pages/" + newPage).then().statusCode(404);
        given().when().get("/api/admin/forms/" + formId).then().statusCode(200).body("targets[0].name", is("Praxis Süd"));
        given().when().get("/api/admin/site-templates").then().statusCode(200).body("templates.name", hasItem("Neue Fassung zum Ausprobieren"));
        assertThat(this.outside("alte-seite")).exists();

        // and again — this time the new version goes online
        given().when().post(VERSION).then().statusCode(200);
        this.page("ganz-neu", "Ganz neu");
        given().when().post(VERSION + "/online").then().statusCode(200).body("published", is(1));
        given().when().get(VERSION).then().statusCode(200).body("started", is(false));
        assertThat(this.outside("ganz-neu")).exists();
        assertThat(this.outside("alte-seite")).doesNotExist();
        given().when().get("/api/admin/forms/" + formId).then().statusCode(404);
        this.answer(formId).then().statusCode(303).header("Location", not(endsWith("/sent/")));
        assertThat(Files.list(Path.of("build/test-media/site-backups")).toList()).isNotEmpty();
    }

    /**
     * Settings that name pages of the old website: its footer leaves and comes back with it; the registration and the frame are no part of what is kept, so
     * they keep their pages until there is no way back — and only lose those, not what else is set.
     */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void noSettingNamesAPageOfTheOldWebsiteOnceTheNewOneIsOnline() {
        final String old = this.publishedPage("rechtliches-alt", "Rechtliches");
        final String footer = "{\"blocks\": [], \"legal\": {\"imprint\": \"" + old + "\"}}";
        TestSettings.put(FooterJson.DRAFT, footer);
        TestSettings.put(FooterJson.PUBLISHED, footer);
        TestSettings.whileSet(RegistrationSettings.KEY, "{\"keepDays\": 7, \"privacyPage\": \"" + old + "\"}", () ->
                TestSettings.whileSet(FrameSettings.KEY, "{\"enabled\": true, \"terms\": \"" + old + "\"}", () -> {
                    given().when().post(VERSION).then().statusCode(200);
                    assertThat(TestSettings.get(FooterJson.DRAFT)).isNull();
                    assertThat(TestSettings.get(FooterJson.PUBLISHED)).isNull();

                    this.back("Aufgeräumt").statusCode(200);
                    assertThat(TestSettings.get(FooterJson.PUBLISHED)).contains(old);
                    assertThat(TestSettings.get(RegistrationSettings.KEY)).contains(old);
                    assertThat(TestSettings.get(FrameSettings.KEY)).contains(old);

                    given().when().post(VERSION).then().statusCode(200);
                    this.page("neu-online", "Neu online");
                    given().when().post(VERSION + "/online").then().statusCode(200);
                    assertThat(TestSettings.get(RegistrationSettings.KEY)).doesNotContain(old).contains("\"keepDays\":7");
                    assertThat(TestSettings.get(FrameSettings.KEY)).doesNotContain(old).contains("\"enabled\":true");
                }));
    }

    /** The pages leave and come back under their ids: so does the area of a person — and in between they do not get the whole website. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theAreaOfAPersonOutlastsANewVersion() throws Throwable {
        final String areaPage = this.page("bereich-fassung", "Bereich");
        final String editor = given().contentType(ContentType.JSON).body(Map.of("name", "Bereich Fassung", "role", Role.EDITOR_NAME))
                .when().post(USERS).then().statusCode(201).extract().path("user.id");
        try {
            given().contentType(ContentType.JSON).body(Map.of("pages", List.of(areaPage))).when().put(USERS + editor + "/areas").then().statusCode(200);

            given().when().post(VERSION).then().statusCode(200);
            final String newPage = this.page("neue-fassung", "Neue Fassung");
            assertThat(this.areaOf(editor).contains(UUID.fromString(newPage))).isFalse();

            this.back("Aufgeräumt").statusCode(200);
            final Area area = this.areaOf(editor);
            assertThat(area.whole()).isFalse();
            assertThat(area.pages()).containsExactly(UUID.fromString(areaPage));
        } finally {
            given().when().delete(USERS + editor).then().statusCode(204);
        }
    }

    /** What a person of the editorial team may change, as asked for each of their requests. */
    private Area areaOf(final String editor) throws Throwable {
        final SecurityIdentity identity = QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal(editor)).addRole(Role.EDITOR_NAME).build();
        return VertxContextSupport.subscribeAndAwait(() -> this.areaService.of(identity));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void withoutANewVersionThereIsNothingToPutOnlineOrBack() {
        given().when().get(VERSION).then().statusCode(200).body("started", is(false));
        given().when().post(VERSION + "/online").then().statusCode(409).body("code", is("version.notStarted"));
        this.back("Nichts").statusCode(409).body("code", is("version.notStarted"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theNewVersionGoesOnlineAlsoWhenTheOldWebsiteCannotBeKeptAsABackup() throws Exception {
        given().when().post(VERSION).then().statusCode(200);
        this.page("ohne-sicherung", "Ohne Sicherung");
        // a file where the folder of the backups should be: the old website cannot be moved there
        final Path backups = Path.of("build/test-media/site-backups");
        final Path aside = Path.of("build/test-media/site-backups-aside");
        final boolean existed = Files.exists(backups);
        if (existed) {
            Files.move(backups, aside);
        }
        Files.writeString(backups, "kein Ordner");
        try {
            given().when().post(VERSION + "/online").then().statusCode(200).body("published", is(1));
            given().when().get(VERSION).then().statusCode(200).body("started", is(false));
            assertThat(this.outside("ohne-sicherung")).exists();
        } finally {
            Files.delete(backups);
            if (existed) {
                Files.move(aside, backups);
            }
        }
    }

    private io.restassured.response.ValidatableResponse back(final String name) {
        return given().contentType(ContentType.JSON).body(Map.of("name", name)).when().post(VERSION + "/back").then();
    }

    private String form(final String name) {
        final Map<String, Object> definition = Map.of("fields", List.of(
                Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name", "en", "Your name"), "required", true)));
        return given().contentType(ContentType.JSON).body(Map.of("name", name, "recipientEmail", "praxis@example.org", "definition", definition))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
    }

    private String page(final String slug, final String title) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", title))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private String publishedPage(final String slug, final String title) {
        final String id = this.page(slug, title);
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);
        // as the admin does after publishing
        given().when().post("/api/admin/site/generate").then().statusCode(204);
        return id;
    }

    private Path outside(final String slug) {
        return this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html");
    }

    private io.restassured.response.Response answer(final String formId) {
        final RequestSpecification request = given().redirects().follow(false).header("Origin", "http://localhost:8080");
        Map.of("view", "de", "name", "Anna Beispiel", "website", "").forEach(request::formParam);
        return request.when().post("/api/form/" + formId);
    }
}
