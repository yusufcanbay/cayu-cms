package de.cayu.cms.core.export;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.publish.control.FrameSettings;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
class ImportTest {

    private static final String IMPORT = "/api/admin/import/cayu";
    private static final String CONTENT = "content.json";
    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String EVENTS = "/api/admin/events/";
    private static final String CATEGORIES = "/api/admin/event-categories/";
    /** A day far ahead, so the date is never past; repeated every week for four weeks. */
    private static final String FIRST_DAY = "2030-05-04";
    private static final String REPEAT_UNTIL = "2030-06-01";
    /** An end before the first day: against the rules (EventRules). */
    private static final String BEFORE_FIRST_DAY = "2030-05-03";
    private static final String STARTS = "18:00:00";
    /** Registration of the date (ticket #31): 30 places, at most 2 persons each — any sensible values. */
    private static final int PLACES = 30;
    private static final int PERSONS = 2;
    /** Size of an uploaded test image (pixels) — small, the content does not matter. */
    private static final int IMAGE_SIZE = 20;
    /** The last version of the export without the calendar (ExportService.WITHOUT_CALENDAR). */
    private static final int WITHOUT_CALENDAR = 5;
    /** The last version of the export without the footer of blocks (ExportService.WITHOUT_FOOTER). */
    private static final int WITHOUT_FOOTER = 7;
    private static final String FOOTER = "/api/admin/footer";
    /** The last version of the export without the pinboard (ExportService.WITHOUT_PINBOARD). */
    private static final int WITHOUT_PINBOARD = 11;
    private static final String NOTES = "/api/admin/pinboard-notes/";
    /** A day long over: an export of last year brings its notes too, they can be put up again. */
    private static final String LONG_OVER = "2020-01-10";
    /** The last version of the export without own CSS (ExportService.WITHOUT_CUSTOM_CSS). */
    private static final int WITHOUT_CUSTOM_CSS = 9;
    private static final String CUSTOM_CSS = "/api/admin/settings/custom-css";

    /** The website of the other tests — an import replaces it, so it is brought back afterwards. */
    private byte[] before;

    @BeforeEach
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void keepTheWebsite() {
        TestSettings.siteWithLanguages();
        this.before = this.exported("?revisions=true");
    }

    @AfterEach
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void bringTheWebsiteBack() {
        this.imported(this.before).statusCode(200);
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void anExportComesBackAsItWasUnderItsIds() throws IOException {
        final String mediaId = given().multiPart("file", "import-bild.png", TestImages.png(TestImages.redBlue(40, 20)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("fileName", "import-bild", "altTexts", Map.of("de", "Rot und Blau", "en", "Red and blue")))
                .when().put("/api/admin/media/" + mediaId).then().statusCode(200);
        final String formId = given().contentType(ContentType.JSON)
                .body(Map.of("name", "Import-Formular", "recipientEmail", "praxis@example.org", "definition", Map.of("fields", List.of(
                        Map.of("id", "name", "type", "text", "label", Map.of("de", "Ihr Name", "en", "Your name"), "required", true)))))
                .when().post("/api/admin/forms").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Süd", "recipientEmail", "sued@example.org"))
                .when().post("/api/admin/forms/" + formId + "/targets").then().statusCode(201);
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "import-seite", "title", "Import-Seite"),
                                "en", Map.of("slug", "import-page", "title", "Import page")),
                        "content", Map.of("blocks", List.of(Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId)),
                                Map.of("type", "form", "id", "f1", "data", Map.of("form", formId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + pageId + "/publish").then().statusCode(200);
        given().contentType(ContentType.JSON).body(List.of(Map.of("labels", Map.of("de", "Import-Seite"), "pageId", pageId),
                        Map.of("labels", Map.of("de", "Anrufen"), "url", "tel:+4930123456", "button", true)))
                .when().put("/api/admin/menus/MAIN").then().statusCode(200);
        final byte[] export = this.exported("?revisions=true");

        // afterwards: the page changed, another one added — the import brings back the state of the export
        final String later = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "spaeter", "title", "Später"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");

        this.imported(export).statusCode(200).body("pages", is(this.count(export, "pages"))).body("media", is(0));

        given().when().get("/api/admin/pages/" + later).then().statusCode(404);
        given().when().get("/api/admin/pages/" + pageId).then().statusCode(200)
                .body("status", is("PUBLISHED"))
                .body("translations.en.title", is("Import page"))
                .body("content.blocks.data.form", hasItem(formId));
        given().when().get("/api/admin/pages/" + pageId + "/revisions").then().statusCode(200).body("size()", is(2));
        given().when().get("/api/admin/forms/" + formId).then().statusCode(200).body("targets[0].name", is("Praxis Süd"));
        given().when().get("/api/admin/menus/MAIN").then().statusCode(200).body("[0].pageId", is(pageId)).body("[1].button", is(true));
        given().when().get("/api/admin/media/" + mediaId).then().statusCode(200);
        // the website as it was before is kept on the server
        assertThat(this.backups()).isNotEmpty();
    }

    /** A file of a medium gone on the server: the export made there still comes in — without that one picture, which the report counts. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void anExportWithoutTheFileOfAMediumStillComesIn() throws IOException {
        final String mediaId = given().multiPart("file", "weg.png", TestImages.png(TestImages.redBlue(IMAGE_SIZE, IMAGE_SIZE)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        final String page = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "bild-weg", "title", "Bild weg")),
                        "content", Map.of("blocks", List.of(Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        Files.delete(Path.of("build/test-media").resolve(mediaId));
        final byte[] export = this.exported("");

        // the website still knows the medium: nothing is missing that was there before
        this.imported(export).statusCode(200).body("mediaMissing", is(0));

        given().when().delete("/api/admin/pages/" + page).then().statusCode(204);
        given().when().delete("/api/admin/media/" + mediaId).then().statusCode(204);
        this.imported(export).statusCode(200).body("media", is(0)).body("mediaMissing", is(1));
        given().when().get("/api/admin/pages/" + page).then().statusCode(200).body("translations.de.title", is("Bild weg"));
        given().when().post("/api/admin/pages/" + page + "/publish").then().statusCode(200);
        // the website is built without the picture
        given().when().post("/api/admin/site/generate").then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void mediaOfAnotherWebsiteAreMadeAnewUnderTheirIds() throws IOException {
        final String mediaId = given().multiPart("file", "fremd.png", TestImages.png(TestImages.redBlue(30, 30)))
                .when().post("/api/admin/media").then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");
        given().when().delete("/api/admin/media/" + mediaId).then().statusCode(204);

        this.imported(export).statusCode(200).body("media", is(1));

        given().when().get("/api/admin/media/" + mediaId).then().statusCode(200).body("fileName", is("fremd.jpg"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void settingsTemplatesAndSubEntriesComeAlongWhatIsGoneIsLeftOut() throws IOException {
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "oben", "title", "Oben"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final String gone = "01a1b780-0000-7000-8000-000000000000";
        final byte[] export = this.changed(this.exported(""), content -> {
            final ObjectNode settings = content.withObjectProperty("settings");
            settings.putObject("homePage").put("pageId", gone);
            settings.putObject("signLanguage").put("pageId", pageId);
            settings.putObject("launch").putArray("legal").add(pageId).add(gone);
            settings.putObject("siteTemplate").put("key", "meine-vorlage");
            settings.putObject("design").put("theme", "sanft").put("color", "kein-farbton");
            // the social media links: one that is no web address (a hand-made file) is left out, the others come in their order
            final ArrayNode social = settings.putObject("social").putArray("list");
            social.addObject().put("platform", "instagram").put("url", "https://instagram.com/import");
            social.addObject().put("platform", "other").put("url", "javascript:alert(1)");
            social.addObject().put("platform", "mastodon").put("url", "https://social.example/@import");
            final ObjectNode post = content.withArray("pages").addObject().put("id", "01a1b780-0000-7000-8000-000000000007").put("type", "POST")
                    .put("status", "DRAFT").put("postDate", "2025-05-01");
            post.putObject("translations").putObject("de").put("slug", "alter-beitrag").put("title", "Alter Beitrag");
            post.putObject("content").putArray("blocks");
            final ObjectNode words = settings.putObject("accessibilityWords");
            words.putObject("de").set("vagueLinks", MAPPER.createObjectNode().<ObjectNode>set("add", MAPPER.createArrayNode().add("klicken"))
                    .set("ignore", MAPPER.createArrayNode()));
            words.withObjectProperty("de").set("emptyAlts", MAPPER.createObjectNode().<ObjectNode>set("add", MAPPER.createArrayNode()).set("ignore", MAPPER.createArrayNode()));
            words.putObject("fr");
            final ObjectNode statement = settings.putObject("accessibilityStatement").put("organisation", "Praxis").put("status", "PARTIAL")
                    .put("pageId", gone).put("formId", gone);
            statement.putArray("made");
            content.withArray("pageTemplates").addObject().put("id", "01a1b780-0000-7000-8000-000000000001").put("name", "Leere Vorlage")
                    .putObject("content").putArray("blocks");
            final ObjectNode main = content.withArray("menuItems").addObject().put("id", "01a1b780-0000-7000-8000-000000000002").put("menu", "MAIN")
                    .put("position", 0).put("pageId", pageId);
            main.putObject("labels").put("de", "Oben");
            final ObjectNode sub = content.withArray("menuItems").addObject().put("id", "01a1b780-0000-7000-8000-000000000003").put("menu", "MAIN")
                    .put("position", 0).put("url", "https://example.org").put("parentId", "01a1b780-0000-7000-8000-000000000002");
            sub.putObject("labels").put("de", "Unten");
            // webhooks do not come along, only that there was one — with its address in an export up to version 10: their answers go by mail until set up again
            final ObjectNode form = content.withArray("forms").addObject().put("id", "01a1b780-0000-7000-8000-000000000005").put("name", "Mit Webhook")
                    .put("recipientEmail", "praxis@example.org").put("webhookUrl", "https://example.org/hook");
            form.putObject("definition").putArray("fields").addObject().put("id", "name").put("type", "text").putObject("label").put("de", "Name");
            form.putArray("targets").addObject().put("id", "01a1b780-0000-7000-8000-000000000006").put("name", "Nord").put("recipientEmail", "nord@example.org")
                    .put("webhook", true);
            form.withArray("targets").addObject().put("id", "01a1b780-0000-7000-8000-000000000008").put("name", "Süd").put("recipientEmail", "sued@example.org")
                    .put("webhook", false);
            // an earlier version the editor would not take: left out, the page comes all the same
            final ObjectNode revision = content.withArray("revisions").addObject().put("id", "01a1b780-0000-7000-8000-000000000004").put("pageId", pageId)
                    .put("reason", "SAVED").put("createdAt", "2026-01-01T10:00:00Z").put("modifiedAt", "2026-01-01T10:00:00Z");
            revision.putObject("translations").putObject("de").put("slug", "oben").put("title", "Alt");
            revision.putObject("content").put("unknown", true).putArray("blocks");
        });

        this.imported(export).statusCode(200).body("webhooks", is(2));

        given().when().get("/api/admin/forms/01a1b780-0000-7000-8000-000000000005").then().statusCode(200).body("targets[0].name", is("Nord"));
        given().when().get("/api/admin/settings/home-page").then().statusCode(200).body("pageId", is((Object) null));
        // a broken value of the design falls back to its default, the rest stays
        given().when().get("/api/admin/settings/design").then().statusCode(200).body("theme", is("sanft"));
        given().when().get("/api/admin/pages/01a1b780-0000-7000-8000-000000000007").then().statusCode(200).body("postDate", is("2025-05-01"));
        given().when().get("/api/admin/page-templates").then().statusCode(200).body("name", hasItem("Leere Vorlage"));
        given().when().get("/api/admin/menus/MAIN").then().statusCode(200).body("[1].level", is(1)).body("[1].url", is("https://example.org"));
        given().when().get("/api/admin/pages/" + pageId + "/revisions").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/admin/footer/stored").then().statusCode(200).body("social.platform", contains("instagram", "mastodon"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void formsOfAnExportFromBeforeTheConsentFieldStillAskForIt() throws IOException {
        // version 4: the form block asked for the consent below the fields of every form
        final int withoutConsentField = 4;
        final String formId = "01a1b780-0000-7000-8000-00000000000a";
        final byte[] export = this.changed(this.exported(""), content -> {
            content.put("version", withoutConsentField);
            final ObjectNode form = content.withArray("forms").addObject().put("id", formId).put("name", "Alt")
                    .put("recipientEmail", "praxis@example.org");
            form.putObject("definition").putArray("fields").addObject().put("id", "name").put("type", "text").putObject("label").put("de", "Name");
        });

        this.imported(export).statusCode(200);

        given().when().get("/api/admin/forms/" + formId).then().statusCode(200)
                .body("definition.steps[0].fields.id", contains("name", "consent"))
                .body("definition.steps[0].fields[1].required", is(true));
    }

    /** Written by hand: a post online without its day. It comes in and is online, and the website is built. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aPostOnlineWithoutADayDoesNotStopTheWebsite() throws IOException {
        final String id = "01a1b780-0000-7000-8000-00000000000b";
        final byte[] export = this.changed(this.exported(""), content -> {
            final ObjectNode post = this.postOnline(content, id);
            post.putObject("publishedContent").putArray("blocks");
        });

        this.imported(export).statusCode(200);

        given().when().get("/api/admin/pages/" + id).then().statusCode(200).body("status", is("PUBLISHED"));
        given().when().post("/api/admin/site/generate").then().statusCode(204);
    }

    /** Online, but without what is online: there is nothing to show, the file is refused as a whole. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aPageOnlineWithoutItsContentIsRefused() throws IOException {
        this.refused(this.exported(""), content -> this.postOnline(content, "01a1b780-0000-7000-8000-00000000000c"));
    }

    private ObjectNode postOnline(final ObjectNode content, final String id) {
        final ObjectNode post = content.withArray("pages").addObject().put("id", id).put("type", "POST").put("status", "PUBLISHED")
                .put("publishedAt", "2026-01-01T10:00:00Z");
        post.putObject("translations").putObject("de").put("slug", "ohne-tag").put("title", "Ohne Tag").put("publishedTitle", "Ohne Tag");
        post.putObject("content").putArray("blocks");
        return post;
    }

    /** A setting that is null in the file (written by hand) is one not chosen. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void settingsThatAreNullAreNotChosen() throws IOException {
        final byte[] export = this.changed(this.exported(""), content -> content.withObjectProperty("settings").putNull("homePage").putNull("signLanguage")
                .putNull("customCss"));

        this.imported(export).statusCode(200);

        given().when().get("/api/admin/settings/home-page").then().statusCode(200).body("pageId", is((Object) null));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void somethingWrongChangesNothing() throws IOException {
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "bleibt", "title", "Bleibt"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");

        this.imported("kein zip".getBytes()).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.changed(export, content -> content.put("version", 99))).statusCode(400).body("code", is("import.newerExport"));
        this.imported(this.changed(export, content -> content.put("format", "etwas-anderes"))).statusCode(400).body("code", is("import.badExport"));
        // a block of a known component with data it does not have, a block with an id far too long: refused like in the editor
        this.imported(this.changed(export, content -> ((ObjectNode) content.withArray("pages").get(0)).putObject("content").putArray("blocks")
                .addObject().put("type", "text").put("id", "x").putObject("data").put("skript", "<script>"))).statusCode(400);
        this.imported(this.changed(export, content -> ((ObjectNode) content.withArray("pages").get(0)).putObject("content").putArray("blocks")
                .addObject().put("type", "text").put("id", "x".repeat(60)))).statusCode(400);
        this.imported(this.withEntry(export, "../../ausserhalb.sh", "#!/bin/sh")).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.withEntry(export, "media/keine-id/bild.jpg", "x")).statusCode(400).body("code", is("import.badExport"));
        final String id = "01a1b780-0000-7000-8000-000000000009";
        this.imported(this.withEntry(export, "media/" + id, "x")).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.withEntry(export, "media/" + id + "/a\\b.jpg", "x")).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.zip(Map.of("LIESMICH.txt", "nur das".getBytes()))).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.withEntry(export, CONTENT, "kein json")).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.changed(export, content -> content.put("version", 2))).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.changed(export, content -> content.put("contentVersion", 99))).statusCode(400).body("code", is("import.newerExport"));
        this.imported(this.changed(export, content -> ((ObjectNode) content.withArray("pages").get(0)).put("status", "GEHEIM"))).statusCode(400)
                .body("code", is("import.badExport"));

        given().when().get("/api/admin/pages/" + pageId).then().statusCode(200).body("translations.de.title", is("Bleibt"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void brokenPartsOfAnExportAreRefusedEachOnItsOwn() throws IOException {
        given().contentType(ContentType.JSON).body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "teil", "title", "Teil"))))
                .when().post("/api/admin/pages").then().statusCode(201);
        final byte[] export = this.exported("");
        final String unknown = "01a1b780-0000-7000-8000-00000000000a";

        this.refused(export, content -> content.put("contentVersion", 0));
        this.refused(export, content -> this.firstPage(content).putObject("translations").putObject("kein schlüssel").put("title", "X"));
        this.refused(export, content -> this.firstPage(content).put("content", "kein inhalt"));
        this.refused(export, content -> this.firstPage(content).put("publishedAt", "gestern"));
        this.refused(export, content -> this.firstPage(content).put("type", "POST").put("postDate", "gestern"));
        // the same page twice: under the same address a conflict, under another the same id
        this.imported(this.changed(export, content -> content.withArray("pages").add(this.firstPage(content).deepCopy()))).statusCode(409)
                .body("code", is("page.slugTaken"));
        this.refused(export, content -> {
            final ObjectNode copy = this.firstPage(content).deepCopy();
            // another address in every language the page has (easy language has none of its own), so only the id is the same
            copy.path("translations").properties().stream().filter(view -> !Languages.isEasy(view.getKey()))
                    .forEach(view -> ((ObjectNode) view.getValue()).put("slug", "anders-" + view.getKey()));
            content.withArray("pages").add(copy);
        });
        // a version of a page that is not in the export, or with a language that is no language key
        this.refused(export, content -> content.withArray("revisions").addObject().put("pageId", unknown));
        this.refused(export, content -> content.withArray("revisions").addObject().put("pageId", this.firstPage(content).path("id").asString())
                .putObject("translations").putObject("kein schlüssel"));
        // menu entries four levels deep, or linking a page that is not in the export
        this.refused(export, content -> {
            final ArrayNode items = content.putArray("menuItems");
            String parent = null;
            for (int level = 0; level <= MenuItemDto.DEEPEST + 1; level++) {
                final String id = "01a1b780-0000-7000-8000-00000000010" + level;
                items.addObject().put("id", id).put("menu", "MAIN").put("url", "/e" + level + "/").put("parentId", parent).putObject("labels").put("de", "E");
                parent = id;
            }
        });
        this.refused(export, content -> content.putArray("menuItems").addObject().put("id", unknown).put("menu", "MAIN").put("pageId", unknown)
                .putObject("labels").put("de", "E"));
        // a medium without an id
        this.refused(export, content -> content.withArray("media").addObject().put("file", "ohne-id.jpg"));
        // settings: a template key that is none, addresses that are no list or have no id, a statement that is no statement
        this.refused(export, content -> content.withObjectProperty("settings").putObject("siteTemplate").put("key", "Kein Schlüssel"));
        this.refused(export, content -> content.withObjectProperty("settings").putObject("addresses").put("list", "keine liste"));
        this.refused(export, content -> content.withObjectProperty("settings").putObject("addresses").putArray("list").addObject().put("name", "Ohne Id"));
        this.refused(export, content -> content.withObjectProperty("settings").put("accessibilityStatement", "keine erklärung"));
    }

    private void refused(final byte[] export, final Change change) throws IOException {
        this.imported(this.changed(export, change)).statusCode(400).body("code", is("import.badExport"));
    }

    private ObjectNode firstPage(final ObjectNode content) {
        return (ObjectNode) content.withArray("pages").get(0);
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void contactBoxesOfAnOlderExportBringTheirAddressesAlong() throws IOException {
        final String pageId = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "import-kontakt", "title", "Kontakt"))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");
        // written before there were addresses: the contact box had its own
        final byte[] older = this.changed(export, content -> {
            content.put("contentVersion", 1);
            ((ObjectNode) content.path("settings")).remove("addresses");
            for (final JsonNode page : content.path("pages")) {
                if (pageId.equals(page.path("id").asString())) {
                    ((ObjectNode) page.path("content")).putArray("blocks").addObject().put("type", "contact-box").put("id", "k1")
                            .putObject("data").put("name", "Praxis Import").put("city", "Importstadt").put("phone", "030 9");
                }
            }
        });

        this.imported(older).statusCode(200);

        final String address = given().when().get("/api/admin/addresses").then().statusCode(200)
                .body("find { it.name == 'Praxis Import' }.city", is("Importstadt")).extract().path("find { it.name == 'Praxis Import' }.id");
        given().when().get("/api/admin/pages/" + pageId).then().statusCode(200).body("content.blocks[0].data.address", is(address))
                .body("content.blocks[0].data.name", is((Object) null));
        // addresses as typed in, else nothing changes
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("settings")).putObject("addresses").putArray("list").addObject()
                .put("id", UUID.randomUUID().toString()).put("phone", "keine Nummer"))).statusCode(400);
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("settings")).putObject("addresses").put("list", "keine Liste")))
                .statusCode(400).body("code", is("import.badExport"));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theCalendarComesBackUnderItsIdsAnOlderExportHasNone() throws IOException {
        final String category = given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", "Ferien", "en", "Holidays")))
                .when().post(CATEGORIES).then().statusCode(201).extract().path("id");
        final Map<String, Object> date = new HashMap<>(Map.of("startDate", FIRST_DAY, "startTime", STARTS, "titles", Map.of("de", "Elternabend", "en", "Parents' evening"),
                "places", Map.of("de", "Aula"), "categories", List.of(category), "status", "PUBLISHED",
                "repeat", Map.of("every", "WEEKLY", "until", REPEAT_UNTIL)));
        date.put("registration", Map.of("places", PLACES, "personsMax", PERSONS, "daysSelectable", true));
        final String event = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");

        // afterwards: renamed, another date added — the import brings back the calendar of the export
        given().contentType(ContentType.JSON).body(Map.of("names", Map.of("de", "Umbenannt"))).when().put(CATEGORIES + category).then().statusCode(200);
        date.put("titles", Map.of("de", "Später"));
        final String later = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");

        this.imported(export).statusCode(200);

        given().when().get(EVENTS + later).then().statusCode(404);
        given().when().get(EVENTS + event).then().statusCode(200).body("startTime", is(STARTS)).body("titles.en", is("Parents' evening"))
                .body("places.de", is("Aula")).body("repeat.until", is(REPEAT_UNTIL)).body("categories", contains(category)).body("status", is("PUBLISHED"))
                .body("registration.places", is(PLACES)).body("registration.personsMax", is(PERSONS)).body("registration.daysSelectable", is(true));
        given().when().get(CATEGORIES).then().statusCode(200).body("find { it.id == '" + category + "' }.names.de", is("Ferien"));

        // a date against the rules or in a category the export does not have: refused, nothing changes
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("calendar").path("events").get(0)).put("endDate", BEFORE_FIRST_DAY)))
                .statusCode(400).body("code", is("import.badExport"));
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("calendar").path("events").get(0)).putArray("categories")
                .add(UUID.randomUUID().toString()))).statusCode(400).body("code", is("import.badExport"));
        this.imported(this.changed(export, content -> content.withArray("/calendar/events").add(content.path("calendar").path("events").get(0).deepCopy())))
                .statusCode(400).body("code", is("import.badExport"));
        given().when().get(EVENTS + event).then().statusCode(200);

        // written before the calendar: the website it came from had none
        this.imported(this.changed(export, content -> content.put("version", WITHOUT_CALENDAR))).statusCode(200);
        given().when().get(EVENTS).then().statusCode(200).body("size()", is(0));
        given().when().get(CATEGORIES).then().statusCode(200).body("size()", is(0));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void thePinboardComesBackInItsOrderAnOlderExportHasNone() throws IOException {
        this.imported(this.changed(this.exported(""), content -> content.put("version", WITHOUT_PINBOARD))).statusCode(200);
        final String image = given().multiPart("file", "pullover.png", TestImages.png(TestImages.redBlue(IMAGE_SIZE, IMAGE_SIZE))).when().post("/api/admin/media")
                .then().statusCode(201).extract().path("id");
        final Map<String, Object> note = new HashMap<>(Map.of("visibleUntil", FIRST_DAY, "status", "PUBLISHED", "imageId", image, "link", "https://example.org",
                "texts", Map.of("de", Map.of("title", "Pullover gefunden", "text", "Blau."), "en", Map.of("title", "Jumper found", "text", "Blue."))));
        final String first = given().contentType(ContentType.JSON).body(note).when().post(NOTES).then().statusCode(201).extract().path("id");
        note.put("texts", Map.of("de", Map.of("title", "Helfer gesucht", "text", "Für das Fest.")));
        note.remove("imageId");
        final String second = given().contentType(ContentType.JSON).body(note).when().post(NOTES).then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");

        // afterwards one is gone and another one there: the import brings back the pinboard of the export
        given().when().delete(NOTES + first).then().statusCode(204);
        given().contentType(ContentType.JSON).body(note).when().post(NOTES).then().statusCode(201);
        this.imported(export).statusCode(200);
        given().when().get(NOTES).then().statusCode(200).body("id", contains(second, first)).body("[1].imageId", is(image))
                .body("[1].texts.en.title", is("Jumper found")).body("[1].link", is("https://example.org")).body("[1].status", is("PUBLISHED"));

        // one over meanwhile comes too; a picture the export does not bring is left out
        this.imported(this.changed(export, content -> this.firstNote(content).put("visibleUntil", LONG_OVER).put("imageId", UUID.randomUUID().toString())))
                .statusCode(200);
        given().when().get(NOTES).then().body("[0].visibleUntil", is(LONG_OVER)).body("[0].imageId", nullValue());

        // against the rules, twice or without what only the server knows: refused, nothing changes
        final List<Change> bad = List.of(
                content -> this.firstNote(content).put("link", "javascript:alert(1)"),
                content -> this.firstNote(content).putObject("texts"),
                content -> this.firstNote(content).put("visibleUntil", "bald"),
                content -> this.firstNote(content).remove("postedAt"),
                content -> this.firstNote(content).remove("id"),
                content -> this.firstNote(content).putObject("texts").putObject("fr").put("title", "Pull").put("text", "Bleu."),
                content -> content.withArray("/pinboard").add(this.firstNote(content).deepCopy()));
        for (final Change change : bad) {
            this.imported(this.changed(export, change)).statusCode(400).body("code", is("import.badExport"));
        }
        given().when().get(NOTES).then().body("size()", is(2));

        // written before the pinboard: the website it came from had none
        this.imported(this.changed(export, content -> content.put("version", WITHOUT_PINBOARD))).statusCode(200);
        given().when().get(NOTES).then().body("size()", is(0));
    }

    private ObjectNode firstNote(final ObjectNode content) {
        return (ObjectNode) content.path("pinboard").get(0);
    }

    /** People signed up are no content of an export: they stay with a date that comes back and go only with one the export does not have. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void registrationsStayWithADateThatComesBack() throws Throwable {
        final Map<String, Object> date = Map.of("startDate", FIRST_DAY, "titles", Map.of("de", "Schulfest"), "categories", List.of(), "status", "PUBLISHED",
                "repeat", Map.of("every", "WEEKLY", "until", REPEAT_UNTIL),
                "registration", Map.of("places", PLACES, "personsMax", PERSONS, "daysSelectable", true));
        final String event = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");
        final String later = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");
        final UUID signedUp = this.signedUpFor(event);
        this.signedUpFor(later);
        final Map<String, Object> renamed = new HashMap<>(date);
        renamed.put("titles", Map.of("de", "Umbenannt"));
        given().contentType(ContentType.JSON).body(renamed).when().put(EVENTS + event).then().statusCode(200);

        this.imported(export).statusCode(200);

        given().when().get(EVENTS + event).then().statusCode(200).body("titles.de", is("Schulfest"));
        assertThat(this.registrationsOf(event)).containsExactly(signedUp);
        assertThat(this.daysOf(signedUp)).isEqualTo(1);
        assertThat(this.registrationsOf(later)).isEmpty();
        given().when().delete(EVENTS + event).then().statusCode(204);
    }

    /** The export is from before the date had registration: people signed up since keep it, else nobody could see them any more. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void aDateWithPeopleSignedUpKeepsItsRegistration() throws Throwable {
        final Map<String, Object> date = new HashMap<>(Map.of("startDate", FIRST_DAY, "titles", Map.of("de", "Schulfest"), "categories", List.of(), "status", "PUBLISHED"));
        final String withPeople = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");
        final String withoutPeople = given().contentType(ContentType.JSON).body(date).when().post(EVENTS).then().statusCode(201).extract().path("id");
        final byte[] export = this.exported("");
        date.put("registration", Map.of("places", PLACES, "personsMax", PERSONS, "daysSelectable", false));
        date.put("titles", Map.of("de", "Umbenannt"));
        for (final String event : List.of(withPeople, withoutPeople)) {
            given().contentType(ContentType.JSON).body(date).when().put(EVENTS + event).then().statusCode(200);
        }
        this.signedUpFor(withPeople);

        this.imported(export).statusCode(200);

        given().when().get(EVENTS + withPeople).then().statusCode(200).body("titles.de", is("Schulfest")).body("registration.places", is(PLACES));
        given().when().get(EVENTS + withoutPeople).then().statusCode(200).body("titles.de", is("Schulfest")).body("registration", nullValue());
        for (final String event : List.of(withPeople, withoutPeople)) {
            given().when().delete(EVENTS + event).then().statusCode(204);
        }
    }

    /** Someone confirmed for the first day of the date; the id of the registration. */
    private UUID signedUpFor(final String event) throws Throwable {
        final UUID id = UUID.randomUUID();
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "INSERT INTO event_registration (id, event_id, name, email, persons, language, status, token_hash, date_created)"
                        + " VALUES (?1, CAST(?2 AS uuid), 'Anna Beispiel', 'anna@example.org', 1, 'de', 'CONFIRMED', ?3, now())")
                .setParameter(1, id).setParameter(2, event).setParameter(3, id.toString()).executeUpdate()
                .flatMap(_ -> session.createNativeQuery("INSERT INTO event_registration_day (registration_id, day) VALUES (?1, ?2)")
                        .setParameter(1, id).setParameter(2, LocalDate.parse(FIRST_DAY)).executeUpdate()))));
        return id;
    }

    private List<UUID> registrationsOf(final String event) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "SELECT id FROM event_registration WHERE event_id = CAST(?1 AS uuid)", UUID.class).setParameter(1, event).getResultList())));
    }

    private long daysOf(final UUID registration) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession().flatMap(session -> session.createNativeQuery(
                "SELECT count(*) FROM event_registration_day WHERE registration_id = ?1", Long.class).setParameter(1, registration).getSingleResult())));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theFooterComesBackAnOlderExportMakesItFromTheFooterMenu() throws IOException {
        final String page = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "import-impressum", "title", "Impressum")), "content", Map.of("blocks", List.of())))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        final Map<String, Object> text = Map.of("id", "t0", "type", FooterJson.TYPE_TEXT, "data", Map.of("text", Map.of("de", "Aus dem Export")));
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(text), "legal", Map.of(FooterJson.IMPRINT, page))).when().put(FOOTER)
                .then().statusCode(200);
        final byte[] export = this.exported("");
        given().contentType(ContentType.JSON).body(Map.of("blocks", List.of(), "legal", Map.of())).when().put(FOOTER).then().statusCode(200);

        this.imported(export).statusCode(200);

        assertThat(TestSettings.get(FooterJson.DRAFT)).contains("Aus dem Export").contains(page);
        // a legal page the export does not have is left out; a block the editor would not take refuses the export
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("settings").path(FooterJson.DRAFT).path(FooterJson.LEGAL))
                .put(FooterJson.PRIVACY, UUID.randomUUID().toString()))).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).doesNotContain(FooterJson.PRIVACY);
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("settings").path(FooterJson.DRAFT).path("blocks").get(0))
                .put("type", "unbekannt"))).statusCode(400).body("code", is("import.badExport"));

        // written before the footer became blocks: made from the footer menu, as it was
        this.imported(this.changed(export, content -> content.put("version", WITHOUT_FOOTER))).statusCode(200);
        assertThat(TestSettings.get(FooterJson.DRAFT)).isNull();
        assertThat(TestSettings.get(FooterJson.PUBLISHED)).isNull();
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void theOwnCssComesBackCheckedAnExportWithoutItEmptiesItAnOlderOneLeavesIt() throws IOException {
        final String css = "a { color: red; }";
        given().contentType(ContentType.JSON).body(Map.of("css", css, "active", true)).when().put(CUSTOM_CSS).then().statusCode(200);
        final byte[] export = this.exported("");
        given().contentType(ContentType.JSON).body(Map.of("css", "", "active", false)).when().put(CUSTOM_CSS).then().statusCode(200);

        this.imported(export).statusCode(200);
        given().when().get(CUSTOM_CSS).then().statusCode(200).body("css", is(css)).body("active", is(true));
        // a hand-made file with what the admin would refuse
        this.imported(this.changed(export, content -> ((ObjectNode) content.path("settings").path("customCss")).put("css", "@import 'x.css';")))
                .statusCode(400).body("code", is("import.badExport"));
        // written before there was own CSS: it says nothing about it, the own CSS here stays
        this.imported(this.changed(export, content -> {
            content.put("version", WITHOUT_CUSTOM_CSS);
            content.withObjectProperty("settings").remove("customCss");
        })).statusCode(200);
        given().when().get(CUSTOM_CSS).then().statusCode(200).body("css", is(css));
        // a website without own CSS: the imported one looks as it did there
        this.imported(this.changed(export, content -> content.withObjectProperty("settings").remove("customCss"))).statusCode(200);
        given().when().get(CUSTOM_CSS).then().statusCode(200).body("css", is("")).body("active", is(false));
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void withoutAFileNothingHappens() {
        given().contentType(ContentType.MULTIPART).multiPart("other", "x").when().post(IMPORT).then().statusCode(400).body("code", is("import.badExport"));
    }

    private interface Change {
        void apply(ObjectNode content);
    }

    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void anImportLeavesWhetherSearchEnginesMayTakeUpTheWebsite() {
        final String site = "/api/admin/settings/site";
        final Map<String, Object> settings = new HashMap<>(given().when().get(site).then().statusCode(200).extract().path("$"));
        final Object saved = settings.get("searchEngines");
        try {
            // an export of a website kept from search engines (a demo) …
            settings.put("searchEngines", false);
            given().contentType(ContentType.JSON).body(settings).when().put(site).then().statusCode(200);
            final byte[] hidden = this.exported("");
            // … into a website that may be found: it stays found
            settings.put("searchEngines", true);
            given().contentType(ContentType.JSON).body(settings).when().put(site).then().statusCode(200);
            this.imported(hidden).statusCode(200);
            given().when().get(site).then().statusCode(200).body("searchEngines", is(true));
        } finally {
            settings.put("searchEngines", saved);
            given().contentType(ContentType.JSON).body(settings).when().put(site).then().statusCode(200);
        }
    }

    private byte[] exported(final String query) {
        return given().when().get("/api/admin/export" + query).then().statusCode(200).extract().asByteArray();
    }

    /** The privacy page of the registration and the pages of the frame stay on the server: one the import takes away is no longer named, one it brings is. */
    @Test
    @TestSecurity(user = "test-admin", roles = "ADMIN")
    void settingsOfTheServerNameNoPageThatIsGone() {
        final String kept = this.draftPage("Bleibt");
        final byte[] export = this.exported("");
        final String gone = this.draftPage("Verschwindet");
        TestSettings.whileSet(RegistrationSettings.KEY, "{\"keepDays\": 7, \"privacyPage\": \"" + gone + "\"}", () ->
                TestSettings.whileSet(FrameSettings.KEY, "{\"enabled\": true, \"terms\": \"" + kept + "\", \"privacy\": \"" + gone + "\"}", () -> {
                    this.imported(export).statusCode(200);
                    assertThat(TestSettings.get(RegistrationSettings.KEY)).doesNotContain(gone).contains("\"keepDays\":7");
                    assertThat(TestSettings.get(FrameSettings.KEY)).doesNotContain(gone).contains(kept);
                }));
        given().when().delete("/api/admin/pages/" + kept).then().statusCode(204);
    }

    private String draftPage(final String title) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", "verweis-" + UUID.randomUUID(), "title", title))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
    }

    private ValidatableResponse imported(final byte[] zip) {
        return given().multiPart("file", "export.zip", zip, "application/zip").when().post(IMPORT).then().log().ifValidationFails();
    }

    private int count(final byte[] zip, final String part) {
        try {
            return MAPPER.readTree(this.entries(zip).get(CONTENT)).path(part).size();
        } catch (final JacksonException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private byte[] changed(final byte[] zip, final Change change) throws IOException {
        final Map<String, byte[]> entries = this.entries(zip);
        final ObjectNode content = (ObjectNode) MAPPER.readTree(entries.get(CONTENT));
        change.apply(content);
        entries.put(CONTENT, MAPPER.writeValueAsBytes(content));
        return this.zip(entries);
    }

    private byte[] withEntry(final byte[] zip, final String name, final String text) throws IOException {
        final Map<String, byte[]> entries = this.entries(zip);
        entries.put(name, text.getBytes());
        return this.zip(entries);
    }

    private Map<String, byte[]> entries(final byte[] zip) {
        final Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
        return entries;
    }

    private byte[] zip(final Map<String, byte[]> entries) throws IOException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (final Map.Entry<String, byte[]> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private List<Path> backups() {
        try (Stream<Path> files = Files.list(Path.of("build/test-media/site-backups"))) {
            return files.toList();
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
