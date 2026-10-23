package de.cayu.cms.core.publish;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.media.control.MediaConfig;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.entity.Media;
import de.cayu.cms.core.publish.control.SiteConfig;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wave-1 components rendered by theme "Klar".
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
        assertThat(html).contains("<a class=\"cayu-button cayu-button--inverse\" href=\"tel:+49123\">Termin</a>");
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
                                "linkLabel", Map.of("de", "Mehr erfahren")))))));

        assertThat(html).contains("<ul class=\"cayu-cards cayu-cards--3\" role=\"list\">");
        assertThat(html).contains("<h2 class=\"cayu-heading\">Leistungen</h2>");
        assertThat(html).contains("<h3 class=\"cayu-card__title\">Vorsorge</h3>");
        assertThat(html).contains("<p class=\"cayu-card__text\">Check-up ab 35</p>");
        assertThat(html).contains("<a class=\"cayu-card__link\" href=\"/impfungen/\">Mehr erfahren</a>");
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
        assertThat(german).contains("<time>08:00</time>–<time>12:00</time>, <time>14:00</time>–<time>18:00</time>");
        assertThat(german).contains("<th scope=\"row\">Freitag</th>");
        assertThat(german).contains("Termine nach Vereinbarung");
        final String english = this.read("en/klar-hours/index.html");
        assertThat(english).contains("<th scope=\"row\">Monday</th>").contains("Opening hours");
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
    void contactBoxWithClickablePhoneAndMail() throws IOException {
        final String html = this.publishPage("klar-kontakt", List.of(Map.of("type", "contact-box", "id", "k1", "data", Map.of(
                "name", "Praxis Dr. Muster",
                "street", "Hauptstraße 1",
                "postalCode", "12345",
                "city", "Musterstadt",
                "phone", "+49 (0)123 / 45-67",
                "email", "info@praxis-muster.de"))));

        assertThat(html).contains("<address class=\"cayu-contact\">");
        assertThat(html).contains("<span><span>12345</span> <span>Musterstadt</span></span>");
        assertThat(html).contains("Telefon: <a href=\"tel:+4901234567\">+49 (0)123 / 45-67</a>");
        assertThat(html).contains("E-Mail: <a href=\"mailto:info@praxis-muster.de\">info@praxis-muster.de</a>");
    }

    @Test
    void callToActionAndButton() throws IOException {
        final String html = this.publishPage("klar-cta", List.of(
                Map.of("type", "call-to-action", "id", "a1", "data", Map.of(
                        "heading", Map.of("de", "Fragen?"),
                        "buttonLabel", Map.of("de", "Anrufen"),
                        "buttonLink", "tel:0123"),
                        "options", Map.of("background", "primary")),
                Map.of("type", "button", "id", "a2", "data", Map.of(
                        "label", Map.of("de", "Zum Kontakt"), "link", "/kontakt/"),
                        "options", Map.of("style", "secondary"))));

        assertThat(html).contains("<section class=\"cayu-block cayu-cta cayu-bg-primary\" aria-label=\"Fragen?\">");
        assertThat(html).contains("<a class=\"cayu-button cayu-button--inverse\" href=\"tel:0123\">Anrufen</a>");
        assertThat(html).contains("<a class=\"cayu-button cayu-button--secondary\" href=\"/kontakt/\">Zum Kontakt</a>");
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
    void mobileMenuWorksWithoutJavaScript() throws IOException {
        final String html = this.publishPage("klar-mobil", List.of());

        assertThat(html).doesNotContain("<script");
        assertThat(this.read("assets/theme.css")).contains(".cayu-nav__mobile");
    }

    private String createMedia(final String fileName, final Map<String, String> altTexts) throws Throwable {
        final Media media = new Media();
        media.setFileName(fileName);
        media.setMimeType("image/jpeg");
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
