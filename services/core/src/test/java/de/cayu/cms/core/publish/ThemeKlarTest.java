package de.cayu.cms.core.publish;

import tools.jackson.databind.ObjectMapper;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.address.TestAddresses;
import de.cayu.cms.core.country.TestCountries;
import de.cayu.cms.core.media.TestImages;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

/**
 * Components rendered by theme "Klar".
 */
@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class ThemeKlarTest {

    private static final String PAGES = "/api/admin/pages";

    @Inject
    SiteConfig siteConfig;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    ObjectMapper objectMapper;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void heroAtTheTopCarriesTheOnlyH1() throws IOException {
        final String html = this.publishPage("klar-hero", List.of(
                Map.of("type", "hero", "id", "h1", "data", Map.of(
                        "heading", Map.of("de", "Ihre Hausarztpraxis"),
                        "text", Map.of("de", "Persönlich und nah."),
                        "buttonLabel", Map.of("de", "Termin"),
                        "buttonLink", "tel:+49123"),
                        "options", Map.of("align", "center")),
                Map.of("type", "hero", "id", "h2", "data", Map.of("heading", Map.of("de", "Zweiter Hero")))));

        assertThat(this.count(html, "<h1")).isEqualTo(1);
        assertThat(html).contains("<h1 class=\"cayu-hero__heading\">Ihre Hausarztpraxis</h1>");
        assertThat(html).contains("<h2 class=\"cayu-hero__heading\">Zweiter Hero</h2>");
        assertThat(html).contains("cayu-hero cayu-bg-primary cayu-align-center");
        assertThat(html).contains("<a class=\"cayu-button cayu-button--inverse\" href=\"tel:+49123\"><span class=\"cayu-button__label\">Termin</span></a>");
        assertThat(html).doesNotContain("cayu-page-title");
    }

    @Test
    void withoutHeroThePageTitleIsTheH1() throws IOException {
        final String html = this.publishPage("klar-ohne-hero", List.of(
                Map.of("type", "heading", "id", "b1", "data", Map.of("text", Map.of("de", "Abschnitt")))));

        assertThat(this.count(html, "<h1")).isEqualTo(1);
        assertThat(html).contains("<h1 class=\"cayu-page-title\">Test klar-ohne-hero</h1>");
    }

    @Test
    void cardsWithDefaultsAndLinks() throws IOException {
        final String html = this.publishPage("klar-karten", List.of(Map.of("type", "cards", "id", "c1", "data", Map.of(
                "heading", Map.of("de", "Leistungen"),
                "items", List.of(
                        Map.of("title", Map.of("de", "Vorsorge"), "text", Map.of("de", "Check-up ab 35")),
                        Map.of("title", Map.of("de", "Impfungen"), "link", "/impfungen/",
                                "linkLabel", Map.of("de", "Mehr erfahren")),
                        Map.of("title", Map.of("de", "Labor"), "link", "/labor/"))))));

        assertThat(html).contains("<ul class=\"cayu-cards cayu-cards--3\" role=\"list\">");
        assertThat(html).contains("<h2 class=\"cayu-heading\">Leistungen</h2>");
        assertThat(html).contains("<h3 class=\"cayu-card__title\">Vorsorge</h3>");
        assertThat(html).contains("<div class=\"cayu-card__text cayu-text\"><p>Check-up ab 35</p></div>");
        assertThat(html).contains("<a class=\"cayu-card__link\" href=\"/impfungen/\">Mehr erfahren</a>");
        // without own link text the card's title (a link always needs a text)
        assertThat(html).contains("<a class=\"cayu-card__link\" href=\"/labor/\">Labor</a>");
    }

    @Test
    void cardsShowAnIconFromTheFixedSetOnly() throws IOException {
        final String html = this.publishPage("klar-symbole", List.of(Map.of("type", "cards", "id", "c1", "data", Map.of(
                "items", List.of(Map.of("icon", "stethoscope", "title", Map.of("de", "Vorsorge")))))));
        // inline SVG (nothing loaded from elsewhere), decoration only
        assertThat(html).contains("<span class=\"cayu-card__icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\"")
                .contains("aria-hidden=\"true\" focusable=\"false\"><path d=\"M6 4h-1");

        // a name outside the set (or anything else) is refused
        given().contentType(ContentType.JSON).body(this.pageBody("klar-symbol-falsch", List.of(Map.of("type", "cards", "id", "c1",
                        "data", Map.of("items", List.of(Map.of("icon", "<svg onload=alert(1)>", "title", Map.of("de", "X"))))))))
                .when().post(PAGES).then().statusCode(400);
        // the whole set: a stored icon name must never vanish from it
        final int iconCount = 238;
        given().when().get("/api/admin/components/icons").then().statusCode(200)
                .body("icons.size()", org.hamcrest.Matchers.is(iconCount)).body("icons.whatsapp", org.hamcrest.Matchers.startsWith("<path d="))
                .body("icons.phone", org.hamcrest.Matchers.startsWith("<path d="))
                .body("groups.general[0]", org.hamcrest.Matchers.is("phone")).body("groups.health[0]", org.hamcrest.Matchers.is("stethoscope"));
    }

    @Test
    void openingHoursUseTranslatedDayNamesAndTable() throws IOException {
        final List<Map<String, Object>> blocks = List.of(Map.of("type", "opening-hours", "id", "o1", "data", Map.of(
                "heading", Map.of("de", "Sprechzeiten", "en", "Opening hours"),
                "days", List.of(
                        Map.of("day", "mon", "from", "08:00", "to", "12:00", "from2", "14:00", "to2", "18:00"),
                        Map.of("day", "fri", "from", "08:00", "to", "12:00")),
                "note", Map.of("de", "Termine nach Vereinbarung"))));
        final String id = this.createPage(Map.of(
                "de", this.translation("klar-zeiten", "Zeiten"),
                "en", this.translation("klar-hours", "Hours")), blocks);
        this.publish(id);

        final String german = this.read("klar-zeiten/index.html");
        assertThat(german).contains("<th scope=\"row\">Montag</th>");
        assertThat(german).contains("<time datetime=\"08:00\">08:00</time>–<time datetime=\"12:00\">12:00</time>, "
                + "<time datetime=\"14:00\">14:00</time>–<time datetime=\"18:00\">18:00</time>");
        assertThat(german).contains("<th scope=\"row\">Freitag</th>");
        assertThat(german).contains("Termine nach Vereinbarung");
        final String english = this.read("en/klar-hours/index.html");
        assertThat(english).contains("<th scope=\"row\">Monday</th>").contains("Opening hours");
        // the times as written in the language in the country of the website (English in Germany: 24 hours), the stored one for the machine
        assertThat(english).contains("<time datetime=\"14:00\">14:00</time>–<time datetime=\"18:00\">18:00</time>");
    }

    @Test
    void openingHoursWithANewEmptyRowStillShowTheBlock() {
        // a block just inserted in the editor starts with one empty row — without times it must still be shown, or it cannot be filled in
        final List<Map<String, Object>> blocks = List.of(Map.of("type", "opening-hours", "id", "o1", "data",
                Map.of("heading", Map.of("de", "Neue Zeiten"), "days", List.of(Map.of()))));
        final String id = this.createPage(Map.of("de", this.translation("klar-zeiten-neu", "Neue Zeiten")), blocks);
        final String html = given().when().get(PAGES + "/" + id + "/preview?view=de").then().statusCode(200).extract().asString();

        assertThat(html).contains("Neue Zeiten").contains("<table class=\"cayu-hours\">");
    }

    @Test
    void openingHoursRejectInvalidTimeAndDay() {
        given().contentType(ContentType.JSON)
                .body(this.pageBody("klar-zeit-falsch", List.of(Map.of("type", "opening-hours", "id", "o1", "data",
                        Map.of("days", List.of(Map.of("day", "mon", "from", "25:00", "to", "12:00")))))))
                .when().post(PAGES).then().statusCode(400);
        given().contentType(ContentType.JSON)
                .body(this.pageBody("klar-tag-falsch", List.of(Map.of("type", "opening-hours", "id", "o1", "data",
                        Map.of("days", List.of(Map.of("day", "feiertag", "from", "08:00", "to", "12:00")))))))
                .when().post(PAGES).then().statusCode(400);
    }

    @Test
    void contactBoxShowsTheMainAddressWithClickablePhoneAndMail() throws IOException {
        final TestAddresses main = TestAddresses.main(Map.of("name", "Praxis Dr. Muster", "street", "Hauptstraße 1", "postalCode", "12345",
                "city", "Musterstadt", "phone", "+49 (0)123 / 45-67", "email", "info@praxis-muster.de"));
        try {
            final String html = this.publishPage("klar-kontakt", List.of(Map.of("type", "contact-box", "id", "k1", "data",
                    Map.of("heading", Map.of("de", "Kontakt")))));

            assertThat(html).contains("<address class=\"cayu-contact cayu-contact--standard\">");
            assertThat(html).contains("<span class=\"cayu-contact__name\">Praxis Dr. Muster</span>");
            assertThat(html).contains("<span>12345 Musterstadt</span>");
            assertThat(html).contains("Telefon: <a href=\"tel:+491234567\">+49 (0)123 / 45-67</a>");
            assertThat(html).contains("E-Mail: <a href=\"mailto:info@praxis-muster.de\">info@praxis-muster.de</a>");
        } finally {
            main.restore();
        }
    }

    @Test
    void contactBoxShowsWhatItIsToShowAsLinesOrButtons() throws IOException {
        final TestAddresses main = TestAddresses.main(Map.of("name", "Praxis Dr. Muster", "street", "Hauptstraße 1", "postalCode", "12345",
                "city", "Musterstadt", "phone", "030 123", "email", "info@praxis-muster.de"));
        final String branch = given().contentType(ContentType.JSON).body(Map.of("name", "Zweigstelle Nord", "city", "Nordstadt", "phone", "040 9"))
                .when().post("/api/admin/addresses").then().statusCode(201).extract().path("id");
        String pageId = null;
        try {
            pageId = this.createPage(Map.of("de", this.translation("klar-kontakt-arten", "Kontakt")), List.of(
                    Map.of("type", "contact-box", "id", "k1", "data", Map.of(), "options", Map.of("look", "plain", "hidePhone", true, "hideEmail", true)),
                    Map.of("type", "contact-box", "id", "k2", "data", Map.of("address", branch, "note", Map.of("de", "<p>Rufen Sie an.</p>")),
                            "options", Map.of("look", "buttons", "background", "primary")),
                    Map.of("type", "contact-box", "id", "k3", "data", Map.of("address", "00000000-0000-4000-8000-000000000000"),
                            "options", Map.of("hideName", true, "hideAddress", true, "hideEmail", true))));
            this.publish(pageId);
            final String html = this.read("klar-kontakt-arten/index.html");

            // the legal notice: name and address as lines of the text, nothing else
            final String plain = html.substring(html.indexOf("cayu-contact-block--plain"), html.indexOf("cayu-contact-block--buttons"));
            assertThat(plain).contains("<address class=\"cayu-contact cayu-contact--plain\">").contains("Praxis Dr. Muster").contains("Hauptstraße 1")
                    .doesNotContain("tel:").doesNotContain("mailto:");
            // another address as buttons: the note first, the phone as the strong button on the coloured tile, no mail it does not have
            final String buttons = html.substring(html.indexOf("cayu-contact-block--buttons"), html.indexOf("cayu-contact-block--standard"));
            assertThat(buttons).contains("cayu-bg-primary").contains("<p>Rufen Sie an.</p>")
                    .contains("<a class=\"cayu-button cayu-button--inverse\" href=\"tel:+49409\">")
                    .contains("<span class=\"cayu-visually-hidden\">Telefon: </span>040 9</span></a>").doesNotContain("mailto:");
            assertThat(buttons.indexOf("Rufen Sie an")).isLessThan(buttons.indexOf("tel:"));
            // an address that is gone: the main one — here only its phone
            final String gone = html.substring(html.indexOf("cayu-contact-block--standard"));
            assertThat(gone).contains("tel:+4930123").doesNotContain("Praxis Dr. Muster").doesNotContain("Hauptstraße").doesNotContain("mailto:");
            // shown on a page: it stays
            given().when().delete("/api/admin/addresses/" + branch).then().statusCode(409).body("code", is("address.inUse"));
        } finally {
            if (pageId != null) {
                given().when().delete(PAGES + "/" + pageId).then().statusCode(204);
            }
            given().when().delete("/api/admin/addresses/" + branch).then().statusCode(204);
            main.restore();
        }
    }

    @Test
    void aButtonCallsOrWritesTheWebsiteWithWhatItsAddressSaysNow() throws IOException {
        final TestAddresses main = TestAddresses.main(Map.of("name", "Praxis Dr. Muster", "phone", "030 123", "email", "info@praxis-muster.de"));
        try {
            final String html = this.publishPage("klar-knopf-website", List.of(
                    Map.of("type", "button", "id", "a1", "data", Map.of("label", Map.of("de", "Anrufen"), "link", "site:phone")),
                    Map.of("type", "button", "id", "a2", "data", Map.of("label", Map.of("de", "Schreiben"), "link", "site:email"))));
            assertThat(html).contains("href=\"tel:+4930123\"").contains("href=\"mailto:info@praxis-muster.de\"").doesNotContain("site:");

            // without a mail address: that button has no target
            given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Dr. Muster", "phone", "040 9"))
                    .when().put("/api/admin/addresses/" + main.id()).then().statusCode(200);
            final String changed = this.read("klar-knopf-website/index.html");
            assertThat(changed).contains("href=\"tel:+49409\"").doesNotContain("mailto:").doesNotContain("site:");
        } finally {
            main.restore();
        }
        // only these two of the website
        given().contentType(ContentType.JSON).body(this.pageBody("klar-knopf-fax", List.of(Map.of("type", "button", "id", "a1",
                "data", Map.of("label", Map.of("de", "Fax"), "link", "site:fax"))))).when().post(PAGES).then().statusCode(400);
    }

    @Test
    void contactBoxFollowsTheCountry() throws IOException {
        final Map<String, Object> usa = TestCountries.usa();
        given().contentType(ContentType.JSON).body(usa).when().put("/api/admin/settings/country").then().statusCode(200);
        final TestAddresses main = TestAddresses.main(Map.of("name", "Springfield Clinic", "city", "Springfield, IL", "postalCode", "62701",
                "phone", "555.123.4567"));
        try {
            final String html = this.publishPage("klar-kontakt-usa", List.of(Map.of("type", "contact-box", "id", "k1", "data", Map.of())));
            assertThat(html).contains("<span>Springfield, IL 62701</span>");
            assertThat(html).contains("<a href=\"tel:+15551234567\">555.123.4567</a>");
        } finally {
            main.restore();
            given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put("/api/admin/settings/country").then().statusCode(200);
        }
    }

    @Test
    void callToActionAndButton() throws IOException {
        final String html = this.publishPage("klar-cta", List.of(
                Map.of("type", "call-to-action", "id", "a1", "data", Map.of(
                        "heading", Map.of("de", "Fragen?"),
                        "buttonLabel", Map.of("de", "Anrufen"),
                        "buttonLink", "tel:0123", "buttonIcon", "phone"),
                        "options", Map.of("background", "primary")),
                Map.of("type", "button", "id", "a2", "data", Map.of(
                        "label", Map.of("de", "Zum Kontakt"), "link", "/kontakt/"),
                        "options", Map.of("style", "secondary"))));

        assertThat(html).contains("<section class=\"cayu-block cayu-cta cayu-bg-primary\" aria-label=\"Fragen?\">");
        assertThat(html).contains("<a class=\"cayu-button cayu-button--inverse\" href=\"tel:0123\"><span class=\"cayu-button__icon\"><svg")
                .contains("</svg></span><span class=\"cayu-button__label\">Anrufen</span></a>");
        assertThat(html).contains("<a class=\"cayu-button cayu-button--secondary\" href=\"/kontakt/\"><span class=\"cayu-button__label\">Zum Kontakt</span></a>");
    }

    @Test
    void linkToAPageLeadsToItsAddressInEachLanguage() throws IOException {
        final String target = this.createPage(Map.of("de", this.translation("klar-ziel", "Ziel"),
                "en", this.translation("klar-target", "Target")), List.of());
        this.publish(target);
        final String id = this.createPage(Map.of("de", this.translation("klar-verweis", "Verweis"),
                "en", this.translation("klar-reference", "Reference")), List.of(
                Map.of("type", "button", "id", "b1", "data", Map.of("label", Map.of("de", "Hin", "en", "There"), "link", "page:" + target)),
                Map.of("type", "cards", "id", "c1", "data", Map.of("items", List.of(Map.of("title", Map.of("de", "Weg", "en", "Way"),
                        "link", "page:00000000-0000-4000-8000-000000000000"))))));
        this.publish(id);

        assertThat(this.read("klar-verweis/index.html")).contains("href=\"/klar-ziel/\"><span class=\"cayu-button__label\">Hin</span>");
        assertThat(this.read("en/klar-reference/index.html")).contains("href=\"/en/klar-target/\"><span class=\"cayu-button__label\">There</span>");
        // a page that does not exist: the card has no link
        assertThat(this.read("klar-verweis/index.html")).doesNotContain("cayu-card__link").doesNotContain("page:");

        given().contentType(ContentType.JSON)
                .body(this.pageBody("klar-verweis-falsch", List.of(Map.of("type", "button", "id", "b1",
                        "data", Map.of("label", Map.of("de", "Hin"), "link", "page:../../etc")))))
                .when().post(PAGES).then().statusCode(400);
    }

    @Test
    void imagesAreCopiedWithAltTextPerLanguage() throws Throwable {
        final String mediaId = this.createMedia("praxis team.jpg", Map.of("de", "Unser Team", "en", "Our team"));
        final String id = this.createPage(Map.of(
                "de", this.translation("klar-bild", "Bild"),
                "en", this.translation("klar-image", "Image")), List.of(
                Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId,
                        "caption", Map.of("de", "Das Team 2026"))),
                Map.of("type", "text-image", "id", "i2", "data", Map.of(
                        "text", Map.of("de", "Willkommen", "en", "Welcome"),
                        "image", mediaId,
                        "alt", Map.of("de", "Eigener Alt-Text")),
                        "options", Map.of("imagePosition", "left"))));
        this.publish(id);

        final String german = this.read("klar-bild/index.html");
        assertThat(german).contains("<img src=\"/media/" + mediaId + "/praxis-team.jpg\" srcset=\"/media/" + mediaId
                + "/praxis-team.jpg 800w\" sizes=\"(min-width: 48rem) 48rem, 100vw\" alt=\"Unser Team\" width=\"800\" height=\"600\" loading=\"lazy\">");
        assertThat(german).contains("<figcaption class=\"cayu-image__caption\">Das Team 2026</figcaption>");
        // own alt text of the block wins
        assertThat(german).contains("alt=\"Eigener Alt-Text\"");
        assertThat(german).contains("cayu-text-image--image-left");
        assertThat(this.read("en/klar-image/index.html")).contains("alt=\"Our team\"");
        assertThat(Files.readAllBytes(this.current().resolve("media/" + mediaId + "/praxis-team.jpg")))
                .isEqualTo("bild".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void unknownMediaIsLeftOut() throws IOException {
        final String html = this.publishPage("klar-ohne-medium", List.of(Map.of("type", "image", "id", "i1", "data",
                Map.of("image", "0192f3c4-0000-7000-8000-000000000000"))));

        assertThat(html).doesNotContain("<img").doesNotContain("<figure");
    }

    @Test
    void teamShowsPhotoNameAndRole() throws Throwable {
        final String mediaId = this.createMedia("anna.jpg", Map.of("de", "Dr. Anna Muster lacht"));
        final String html = this.publishPage("klar-team", List.of(Map.of("type", "team", "id", "t1", "data", Map.of(
                "heading", Map.of("de", "Unser Team"),
                "members", List.of(
                        Map.of("name", "Dr. Anna Muster", "role", Map.of("de", "Fachärztin für Allgemeinmedizin"),
                                "image", mediaId),
                        Map.of("name", "Ben Beispiel", "text", Map.of("de", "Seit 2010 bei uns")))))));

        assertThat(html).contains("<ul class=\"cayu-team cayu-team--3\" role=\"list\">");
        assertThat(html).contains("<h3 class=\"cayu-team__name\">Dr. Anna Muster</h3>");
        assertThat(html).contains("<p class=\"cayu-team__role\">Fachärztin für Allgemeinmedizin</p>");
        assertThat(html).contains("alt=\"Dr. Anna Muster lacht\"");
        assertThat(html).contains("<div class=\"cayu-team__text cayu-text\"><p>Seit 2010 bei uns</p></div>");
        assertThat(this.count(html, "<img class=\"cayu-team__image\"")).isEqualTo(1);
        // Ben without a photo: a plain head in its place, so the row stays even — decoration only
        assertThat(this.count(html, "<div class=\"cayu-team__image cayu-team__avatar\" aria-hidden=\"true\"><svg")).isEqualTo(1);
    }

    @Test
    void logosAreNamedByTheirNameOnceAndLinkWhereALinkIsGiven() throws Throwable {
        // the medium has an alt text of its own: the logo still says its name, the one thing a visitor needs to know
        final String mediaId = this.createMedia("partner.png", Map.of("de", "Grünes Blatt auf Weiß"));
        final List<Map<String, Object>> logos = List.of(
                Map.of("name", Map.of("de", "Förderverein"), "image", mediaId, "link", "https://example.org/"),
                Map.of("name", Map.of("de", "Gütesiegel"), "image", mediaId));
        final String html = this.publishPage("klar-logos", List.of(Map.of("type", "logos", "id", "l1",
                "data", Map.of("heading", Map.of("de", "Mit wem wir zusammenarbeiten"), "logos", logos), "options", Map.of("logoColor", "gray"))));

        assertThat(html).contains("<ul class=\"cayu-logos cayu-logos--gray\" role=\"list\">");
        // in the page (the head may describe the picture of a shared link with the alt text of the medium)
        final String body = html.substring(html.indexOf("<body"));
        assertThat(body).contains("alt=\"Förderverein\"").contains("alt=\"Gütesiegel\"").doesNotContain("Grünes Blatt");
        // only the logo with an address is a link, named by its alt text
        assertThat(this.count(html, "<a class=\"cayu-logos__link\" href=\"https://example.org/\">")).isEqualTo(1);
        assertThat(this.count(html, "<a class=\"cayu-logos__link\"")).isEqualTo(1);
        assertThat(html).doesNotContain("cayu-logos__name");
    }

    @Test
    void logosWithNamesShowThemAsTextAndLeaveTheImageUndescribed() throws Throwable {
        final String mediaId = this.createMedia("siegel.png", Map.of());
        final String html = this.publishPage("klar-logos-namen", List.of(Map.of("type", "logos", "id", "l1",
                "data", Map.of("logos", List.of(Map.of("name", Map.of("de", "Gütesiegel"), "image", mediaId))), "options", Map.of("showNames", true))));

        // the name is read once: as the text below, the image beside it alt="" (WCAG 1.1.1 — no double announcement)
        assertThat(html).contains("<span class=\"cayu-logos__name\">Gütesiegel</span>").contains("alt=\"\"").doesNotContain("alt=\"Gütesiegel\"");
        assertThat(html).contains("cayu-logos--color");
    }

    @Test
    void aLogoNeedsItsNameInEveryLanguageBeforeThePageGoesOnline() throws Throwable {
        final String mediaId = this.createMedia("ohne-name.png", Map.of("de", "Logo"));
        final String id = this.createPage(Map.of("de", this.translation("klar-logos-pflicht", "Logos")), List.of(
                Map.of("type", "logos", "id", "l1", "data", Map.of("logos", List.of(Map.of("name", Map.of("de", ""), "image", mediaId))))));

        given().when().get(PAGES + "/" + id).then().statusCode(200).body("views.de.missing.field", contains("logos[0].name"));
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(400);
    }

    @Test
    void donationsShowTheAccountAsTextAndAsACodeForTheBankingApp() throws Throwable {
        // typed with spaces and small letters; the usual German example, no real account
        final String html = this.publishPage("klar-spenden", List.of(Map.of("type", "donation", "id", "d1", "data", Map.of(
                "holder", "Förderverein Muster", "iban", "de02 1203 0000 0000 2020 51", "purpose", "Spende", "amount", 25))));

        assertThat(html).contains(">Förderverein Muster</span></dd>").contains(">DE02 1203 0000 0000 2020 51</span></dd>")
                .contains(">Spende</span></dd>").contains(">25,00\u00a0€</dd>");
        assertThat(html).contains("role=\"img\" aria-label=\"QR-Code: Überweisung an Förderverein Muster\"><svg");
        // the button is hidden until its script runs, and the script is on the website
        assertThat(html).containsPattern("data-copy=\"DE02 1203 0000 0000 2020 51\"[^>]* hidden>IBAN kopieren</button>");
        assertThat(html).contains("<script src=\"/assets/copy.js?v=");
        assertThat(this.read("assets/copy.js")).contains("data-copy");
        assertThat(html).doesNotContain("data-cayu-made");
    }

    @Test
    void onlyPagesWithDonationsLoadTheirScriptAndAnEmptyAmountIsNotShown() throws Throwable {
        final String without = this.publishPage("klar-ohne-spenden", List.of(Map.of("type", "divider", "id", "t1")));
        assertThat(without).doesNotContain("copy.js");

        final String open = this.publishPage("klar-spenden-offen", List.of(Map.of("type", "donation", "id", "d1", "data", Map.of(
                "holder", "Förderverein Muster", "iban", "DE02120300000000202051"))));
        assertThat(open).doesNotContain("Betrag</dt>").doesNotContain("Verwendungszweck</dt>").contains("<svg");
    }

    @Test
    void donationsNeedHolderAndIbanBeforeThePageGoesOnline() throws Throwable {
        final String id = this.createPage(Map.of("de", this.translation("klar-spenden-pflicht", "Spenden")), List.of(
                Map.of("type", "donation", "id", "d1", "data", Map.of("purpose", "Spende"))));

        given().when().get(PAGES + "/" + id).then().statusCode(200).body("views.de.missing.field", containsInAnyOrder("holder", "iban"));
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(400);
    }

    @Test
    void teamShowsTheChosenSectionOfThePhoto() throws Throwable {
        final String mediaId = this.createMedia("anna.jpg", Map.of("de", "Dr. Anna Muster lacht"));
        // a real photo: the left half red, the right half blue
        Files.write(this.mediaConfig.dir().toAbsolutePath().resolve(mediaId), TestImages.jpeg(TestImages.redBlue(800, 600)));
        final String html = this.publishPage("klar-team-ausschnitt", List.of(Map.of("type", "team", "id", "t1", "data", Map.of(
                "members", List.of(Map.of("name", "Dr. Anna Muster", "image", mediaId,
                        "imageCropX", 0, "imageCropY", 50, "imageCropZoom", 200))))));

        final String src = "/media/" + mediaId + "/anna-crop-0-50-200.jpg";
        assertThat(html).contains("src=\"" + src + "\" srcset=\"" + src + " 300w\"");
        assertThat(html).contains("width=\"300\" height=\"300\"");
        assertThat(html).doesNotContain("/media/" + mediaId + "/anna.jpg");
        // the website's file is the left, red square — the original stays as it is
        final BufferedImage section = ImageIO.read(this.current().resolve(src.substring(1)).toFile());
        assertThat(section.getWidth()).isEqualTo(300);
        assertThat(new Color(section.getRGB(150, 150)).getRed()).isGreaterThan(200);
        final BufferedImage original = ImageIO.read(this.mediaConfig.dir().toAbsolutePath().resolve(mediaId).toFile());
        assertThat(original.getWidth()).isEqualTo(800);
    }

    @Test
    void sectionOutOfRangeIsRejected() throws Throwable {
        final String mediaId = this.createMedia("anna.jpg", Map.of());
        given().contentType(ContentType.JSON).body(this.pageBody("klar-team-zu-gross", List.of(Map.of("type", "team",
                        "id", "t1", "data", Map.of("members", List.of(Map.of("name", "Anna", "image", mediaId,
                                "imageCropZoom", 401)))))))
                .when().post(PAGES).then().statusCode(400);
    }

    @Test
    void faqOpensWithoutJavaScript() throws IOException {
        final String html = this.publishPage("klar-faq", List.of(Map.of("type", "faq", "id", "f1", "data", Map.of(
                "heading", Map.of("de", "Häufige Fragen"),
                "items", List.of(Map.of(
                        "question", Map.of("de", "Brauche ich einen Termin?"),
                        "answer", Map.of("de", "Ja, bitte rufen Sie vorher an.")))))));

        assertThat(html).contains("<details class=\"cayu-faq__item\">");
        assertThat(html).contains("<summary class=\"cayu-faq__question\"><span>Brauche ich einen Termin?</span></summary>");
        assertThat(html).contains("<div class=\"cayu-faq__answer cayu-text\"><p>Ja, bitte rufen Sie vorher an.</p></div>");
        assertThat(html).doesNotContain("<script");
    }

    @Test
    void quoteStarsAreReadOutPerLanguage() throws IOException {
        final String id = this.createPage(Map.of(
                "de", this.translation("klar-zitat", "Zitat"),
                "en", this.translation("klar-quote", "Quote")), List.of(Map.of("type", "quote", "id", "q1", "data", Map.of(
                "text", Map.of("de", "Sehr freundlich und kompetent.", "en", "Very friendly and competent."),
                "author", Map.of("de", "Maria K., Patientin"),
                "rating", 4))));
        this.publish(id);

        final String german = this.read("klar-zitat/index.html");
        // drawn stars: four filled, one only outlined — read out as text
        assertThat(this.count(german, "<svg class=\"cayu-quote__star\"")).isEqualTo(4);
        assertThat(this.count(german, "<svg class=\"cayu-quote__star cayu-quote__star--empty\"")).isEqualTo(1);
        assertThat(german).contains("<span class=\"cayu-visually-hidden\">4 von 5 Sternen</span>").doesNotContain("★");
        assertThat(german).contains("<p>Sehr freundlich und kompetent.</p>");
        assertThat(german).contains("<figcaption class=\"cayu-quote__author\">Maria K., Patientin</figcaption>");
        assertThat(this.read("en/klar-quote/index.html")).contains("4 out of 5 stars");
    }

    @Test
    void quoteRejectsRatingOutsideOneToFive() {
        for (final Object rating : List.of(6, 0, "4")) {
            given().contentType(ContentType.JSON)
                    .body(this.pageBody("klar-sterne-falsch", List.of(Map.of("type", "quote", "id", "q1", "data",
                            Map.of("text", Map.of("de", "Gut"), "rating", rating)))))
                    .when().post(PAGES).then().statusCode(400);
        }
    }

    @Test
    void dividerIsALineOrOnlySpace() throws IOException {
        final String html = this.publishPage("klar-trenner", List.of(
                Map.of("type", "divider", "id", "d1"),
                Map.of("type", "divider", "id", "d2", "options", Map.of("style", "space", "spacing", "large"))));

        assertThat(html).contains("<div class=\"cayu-divider cayu-divider--medium\">");
        assertThat(html).contains("<div class=\"cayu-divider cayu-divider--large\">");
        assertThat(this.count(html, "<hr")).isEqualTo(1);
    }

    @Test
    void subheadingsInLongTextsSitOneLevelBelowTheBlockHeading() throws Throwable {
        final String mediaId = this.createMedia("ben.jpg", Map.of("de", "Dr. Ben Beispiel"));
        final String curriculumVitae = "<h1>Lebenslauf</h1><ul><li>2014 Approbation</li></ul>";
        final String html = this.publishPage("klar-zwischen", List.of(
                Map.of("type", "text", "id", "t1", "data", Map.of("text", Map.of("de", curriculumVitae))),
                Map.of("type", "text-image", "id", "ti1", "data", Map.of(
                        "heading", Map.of("de", "Dr. Ben Beispiel"), "text", Map.of("de", curriculumVitae), "image", mediaId)),
                Map.of("type", "text-image", "id", "ti2", "data", Map.of("text", Map.of("de", curriculumVitae), "image", mediaId)),
                Map.of("type", "cards", "id", "c1", "data", Map.of("items", List.of(
                        Map.of("title", Map.of("de", "Karte"), "text", Map.of("de", curriculumVitae)))))));

        // text: below the page title; text and image: below its heading, or below the page title without one
        assertThat(this.count(html, "<h2>Lebenslauf</h2>")).isEqualTo(2);
        assertThat(this.count(html, "<h3>Lebenslauf</h3>")).isEqualTo(1);
        // short texts (cards) keep no headings
        assertThat(html).contains("<p>Lebenslauf</p>");
        // the image width is a class (one per step), no inline style
        assertThat(html).contains("cayu-text-image cayu-text-image--side cayu-text-image--image-right cayu-text-image--w50");
        assertThat(html).doesNotContain("data-cayu-resize");
    }

    @Test
    void galleryOpensEveryImageLargeInAWindowWithACloseButton() throws Throwable {
        final String withAlt = this.createMedia("garten.jpg", Map.of("de", "Garten der Praxis"));
        final String withoutAlt = this.createMedia("flur.jpg", Map.of());
        final String html = this.publishPage("klar-galerie", List.of(Map.of("type", "gallery", "id", "g1", "data", Map.of(
                "images", List.of(
                        Map.of("image", withAlt, "caption", Map.of("de", "Im Sommer")),
                        Map.of("image", withoutAlt, "decorative", true))),
                "options", Map.of("columns", 4))));

        assertThat(html).contains("<ul class=\"cayu-gallery cayu-gallery--4\" role=\"list\">");
        // the first block of the page, its first image: a button opens its window (no script)
        assertThat(html).contains("<button class=\"cayu-gallery__link\" type=\"button\" commandfor=\"cayu-zoom-0-0\" command=\"show-modal\" popovertarget=\"cayu-zoom-0-0\"><picture>");
        assertThat(html).contains("<dialog class=\"cayu-zoom\" id=\"cayu-zoom-0-0\" popover closedby=\"any\" aria-label=\"Garten der Praxis\">");
        assertThat(html).contains("command=\"close\" popovertarget=\"cayu-zoom-0-0\" popovertargetaction=\"hide\">");
        assertThat(html).contains("<span class=\"cayu-visually-hidden\">Bild schließen</span>");
        assertThat(html).containsPattern("<img class=\"cayu-zoom__image\" src=\"/media/" + withAlt + "/[^\"]*garten[^\"]*\\.jpg\"");
        assertThat(html).contains("alt=\"Garten der Praxis\"");
        assertThat(html).contains("<figcaption class=\"cayu-gallery__caption\">Im Sommer</figcaption>");
        assertThat(html).contains("<figcaption class=\"cayu-zoom__caption\">Im Sommer</figcaption>");
        // a decorative image has alt="" — its button and its window still need a name
        assertThat(html).contains("popovertarget=\"cayu-zoom-0-1\" aria-label=\"Bild in voller Größe öffnen\">");
        assertThat(html).contains("id=\"cayu-zoom-0-1\" popover closedby=\"any\" aria-label=\"Bild in voller Größe\">");
        assertThat(html).containsPattern("/flur\\.jpg\"[^>]*alt=\"\"");
    }

    @Test
    void galleryInTwoRowsHidesTheRestBehindShowAll() throws Throwable {
        // three columns: two rows are six images, the seventh goes behind "show all"
        final int columns = 3;
        final int images = 7;
        final String medium = this.createMedia("reihe.jpg", Map.of("de", "Reihe"));
        final List<Map<String, Object>> list = Collections.nCopies(images, Map.of("image", medium));
        final String html = this.publishPage("klar-galerie-reihen", List.of(Map.of("type", "gallery", "id", "g1",
                "data", Map.of("images", list), "options", Map.of("columns", columns, "display", "rows"))));

        final String visible = html.substring(0, html.indexOf("<details class=\"cayu-gallery-more\">"));
        final String behind = html.substring(html.indexOf("<details class=\"cayu-gallery-more\">"));
        assertThat(this.count(visible, "<li class=\"cayu-gallery__item\"")).isEqualTo(columns + columns);
        assertThat(this.count(behind, "<li class=\"cayu-gallery__item\"")).isEqualTo(images - columns - columns);
        assertThat(behind).contains("Alle 7 Bilder zeigen").contains("Weniger Bilder zeigen");
    }

    @Test
    void galleryInTwoRowsWithFewImagesShowsThemAll() throws Throwable {
        // two rows of three hold all four images: no "show all"
        final int images = 4;
        final String medium = this.createMedia("wenige.jpg", Map.of("de", "Wenige"));
        final List<Map<String, Object>> list = Collections.nCopies(images, Map.of("image", medium));
        final String html = this.publishPage("klar-galerie-wenige", List.of(Map.of("type", "gallery", "id", "g1",
                "data", Map.of("images", list), "options", Map.of("display", "rows"))));

        assertThat(html).doesNotContain("cayu-gallery-more");
        assertThat(this.count(html, "<li class=\"cayu-gallery__item\"")).isEqualTo(images);
    }

    @Test
    void galleryInOneRowIsANamedRegionReachableWithTheKeyboard() throws Throwable {
        final String medium = this.createMedia("blaettern.jpg", Map.of("de", "Blättern"));
        final String html = this.publishPage("klar-galerie-blaettern", List.of(Map.of("type", "gallery", "id", "g1",
                "data", Map.of("images", List.of(Map.of("image", medium), Map.of("image", medium))), "options", Map.of("display", "scroll"))));

        assertThat(html).contains("<div class=\"cayu-gallery-scroll\" role=\"region\" tabindex=\"0\" aria-label=\"Bilder zum Durchblättern\""
                + " data-previous=\"Vorige Bilder\" data-next=\"Nächste Bilder\">");
        assertThat(html).contains("<ul class=\"cayu-gallery cayu-gallery--scroll cayu-gallery--3\" role=\"list\">");
    }

    @Test
    void videoHasSubtitlesPerLanguageAndAWrittenVersion() throws Throwable {
        final String video = this.createMedia("sprechstunde.mp4", "video/mp4", Map.of());
        final String poster = this.createMedia("vorschau.jpg", Map.of());
        final String german = this.createMedia("de.vtt", "text/vtt", Map.of());
        final String english = this.createMedia("en.vtt", "text/vtt", Map.of());
        final String id = this.createPage(Map.of(
                "de", this.translation("klar-video", "Video"),
                "en", this.translation("klar-video-en", "Video")), List.of(
                Map.of("type", "video", "id", "v1", "data", Map.of(
                        "video", video, "poster", poster,
                        "captions", Map.of("de", german, "en", english),
                        "title", Map.of("de", "So läuft die Sprechstunde"),
                        "transcript", Map.of("de", "Frau Dr. Muster begrüßt Sie am Empfang."))),
                // an image is no video: left out
                Map.of("type", "video", "id", "v2", "data", Map.of("video", poster))));
        this.publish(id);

        final String html = this.read("klar-video/index.html");
        assertThat(html).contains("<video class=\"cayu-video__player\" controls playsinline preload=\"none\" poster=\"/media/"
                + poster + "/vorschau.jpg\">");
        assertThat(html).contains("<source src=\"/media/" + video + "/sprechstunde.mp4\" type=\"video/mp4\">");
        assertThat(html).contains("<track kind=\"captions\" src=\"/media/" + german + "/de.vtt\" srclang=\"de\" label=\"Untertitel\" default>");
        assertThat(html).contains("<figcaption class=\"cayu-video__title\">So läuft die Sprechstunde</figcaption>");
        assertThat(html).contains("<summary>Textfassung des Videos</summary>");
        // HTML: a caption is the first or the last part of its figure — the transcript follows after it
        final String figure = html.substring(html.indexOf("<figure class=\"cayu-video__figure"), html.indexOf("</figure>"));
        assertThat(figure.stripTrailing()).endsWith("</figcaption>");
        assertThat(html).doesNotContain("autoplay");
        assertThat(this.count(html, "<video")).isEqualTo(1);
        assertThat(this.read("en/klar-video-en/index.html"))
                .contains("src=\"/media/" + english + "/en.vtt\" srclang=\"en\" label=\"Subtitles\"");
        assertThat(this.current().resolve("media/" + video + "/sprechstunde.mp4")).exists();
    }

    @Test
    void unchangedMediaAreLinkedToThePreviousReleaseInsteadOfCopied() throws Throwable {
        final String mediaId = this.createMedia("link.jpg", Map.of("de", "Verknüpftes Bild"));
        final String id = this.createPage(Map.of("de", this.translation("klar-link", "Link")), List.of(
                Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))));
        this.publish(id);
        final Path first = this.current().resolve("media/" + mediaId + "/link.jpg").toRealPath();
        this.publish(id);
        final Path second = this.current().resolve("media/" + mediaId + "/link.jpg").toRealPath();

        assertThat(second).isNotEqualTo(first);
        assertThat(Files.isSameFile(first, second)).isTrue();
    }

    @Test
    void imagesNeedADescriptionOrTheDecorativeMark() throws Throwable {
        final String mediaId = this.createMedia("ohne-text.jpg", Map.of());
        final String id = this.createPage(Map.of("de", this.translation("klar-alt-pflicht", "Alt")), List.of(
                Map.of("type", "image", "id", "i1", "data", Map.of("image", mediaId))));

        // without any description the image counts as a missing text — the page cannot go online
        given().when().get(PAGES + "/" + id).then().statusCode(200)
                .body("views.de.missing.field", contains("image"));
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(400);

        final Map<String, Object> body = new HashMap<>();
        body.put("translations", Map.of("de", this.translation("klar-alt-pflicht", "Alt")));
        body.put("content", Map.of("blocks", List.of(Map.of("type", "image", "id", "i1",
                "data", Map.of("image", mediaId, "decorative", true)))));
        body.put("version", given().when().get(PAGES + "/" + id).then().extract().path("version"));
        given().contentType(ContentType.JSON).body(body).when().put(PAGES + "/" + id).then().statusCode(200)
                .body("views.de.missing", empty());
        this.publish(id);
        assertThat(this.read("klar-alt-pflicht/index.html")).contains("alt=\"\"");
    }

    @Test
    void mobileMenuWorksWithoutJavaScript() throws IOException {
        final String html = this.publishPage("klar-mobil", List.of());

        assertThat(html).doesNotContain("<script");
        assertThat(this.read("assets/theme.css")).contains(".cayu-nav__mobile");
    }

    private String createMedia(final String fileName, final Map<String, String> altTexts) throws Throwable {
        return this.createMedia(fileName, "image/jpeg", altTexts);
    }

    private String createMedia(final String fileName, final String mimeType, final Map<String, String> altTexts) throws Throwable {
        final Media media = new Media();
        media.setFileName(fileName);
        media.setMimeType(mimeType);
        media.setSizeBytes(4);
        media.setWidth(800);
        media.setHeight(600);
        media.setAltTexts(this.objectMapper.valueToTree(altTexts));
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> this.mediaRepository.persist(media)));
        final Path dir = this.mediaConfig.dir().toAbsolutePath();
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(media.getId().toString()), "bild");
        return media.getId().toString();
    }

    private String publishPage(final String slug, final List<?> blocks) throws IOException {
        final String id = given().contentType(ContentType.JSON).body(this.pageBody(slug, blocks))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        this.publish(id);
        return this.read(slug + "/index.html");
    }

    private Map<String, Object> pageBody(final String slug, final List<?> blocks) {
        return Map.of("type", "PAGE", "translations", Map.of("de", this.translation(slug, "Test " + slug)),
                "content", Map.of("blocks", blocks));
    }

    private String createPage(final Map<String, ?> translations, final List<?> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", translations, "content", Map.of("blocks", blocks)))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private Map<String, Object> translation(final String slug, final String title) {
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", slug);
        translation.put("title", title);
        return translation;
    }

    private void publish(final String id) {
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
    }

    private int count(final String text, final String needle) {
        final Matcher matcher = Pattern.compile(Pattern.quote(needle)).matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private Path current() {
        return this.siteConfig.dir().toAbsolutePath().resolve("current");
    }

    private String read(final String file) throws IOException {
        return Files.readString(this.current().resolve(file), StandardCharsets.UTF_8);
    }
}
