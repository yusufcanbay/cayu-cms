package de.cayu.cms.core.address;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The QR code of a contact box (#48): with the option on, the shown address is written as a contact card and its QR code next to the page — and
 * the page shows both; with it off, there is nothing of it, the page as before.
 */
@QuarkusTest
@TestSecurity(user = "test-editor", roles = "EDITOR")
class ContactCardTest {

    private static final String PAGES = "/api/admin/pages";
    /** A name with a comma and a semicolon: both separate parts in a vCard, so they must be escaped. */
    private static final String NAME = "Müller, Schmidt; Partner";
    /** How the editor gets the card: no file, it is in the page. */
    private static final String VCARD_DATA = "data:text/vcard;charset=utf-8;base64,";
    private static final String FULL_NAME = "FN:";
    /** How the note of a card with opening hours starts, on a German page. */
    private static final String HOURS = "NOTE:Öffnungszeiten: ";
    private static final String VCF_LINK = "action=\"/vcard/";
    private static final String SVG_LINK = "src=\"/vcard/";

    @Inject
    SiteConfig siteConfig;

    private TestAddresses kept;

    @BeforeEach
    void startWithout() {
        TestSettings.siteWithLanguages();
        this.kept = TestAddresses.none();
    }

    @AfterEach
    void giveBack() {
        this.kept.restore();
    }

    @Test
    void withTheOptionTheCardAndItsQrCodeAreWrittenAndShown() throws IOException {
        final String id = this.created(Map.of("name", NAME, "street", "Lindenweg 3", "postalCode", "12345", "city", "Musterstadt", "phone", "030 123456"));
        final String page = this.publishedPage("karte-an", Map.of(ContactField.ADDRESS, id), Map.of(ContactField.SHOW_QR, true));
        final String vcf;
        try {
            final String html = Files.readString(this.site("karte-an/index.html"));
            vcf = this.linked(html, VCF_LINK);
            final String svg = this.linked(html, SVG_LINK);
            assertThat(html).contains("alt=\"QR-Code: Kontakt von Müller, Schmidt; Partner speichern\"").contains("\">Als Datei</button></form>")
                    .contains(">Kontakt in Ihr Adressbuch übernehmen:</p>");
            assertThat(Files.readString(this.site(vcf))).startsWith("BEGIN:VCARD\r\nVERSION:3.0\r\n")
                    .contains("FN:Müller\\, Schmidt\\; Partner\r\n")
                    .contains("ADR;TYPE=WORK:;;Lindenweg 3;Musterstadt;;12345;\r\n")
                    // from abroad too: the country's trunk prefix goes, its code comes
                    .contains("TEL;TYPE=WORK,VOICE:+4930123456\r\n")
                    .contains("URL:" + this.siteConfig.baseUrl())
                    // no e-mail typed in: no line for it
                    .doesNotContain("EMAIL")
                    .endsWith("END:VCARD\r\n");
            assertThat(Files.readString(this.site(svg))).startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ").contains("fill=\"#fff\"")
                    .contains("<path d=\"M").contains("fill=\"#000\"").endsWith("</svg>");
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
        // the box gone: so is the card, on the next publishing
        final String other = this.publishedPage("karte-weg", Map.of(ContactField.ADDRESS, id), Map.of());
        try {
            assertThat(this.site(vcf)).doesNotExist();
        } finally {
            given().when().delete(PAGES + "/" + other).then().statusCode(204);
        }
    }

    @Test
    void theCardHasTheOpeningHoursOfItsPageAndTwoPagesWithOtherHoursGetTwoCards() throws IOException {
        final String id = this.created(Map.of("name", "Praxis Sonne"));
        final Map<String, Object> box = this.box(id);
        final String morning = this.publishedPage("karte-morgens", List.of(box, hours(List.of(Map.of("day", "mon", "from", "08:00", "to", "12:00",
                "from2", "15:00", "to2", "18:00"), Map.of("day", "tue", "from", "09:00", "to", "13:00")))));
        final String evening = this.publishedPage("karte-abends", List.of(box, hours(List.of(Map.of("day", "fri", "from", "17:00", "to", "20:00")))));
        try {
            final String first = this.linked(Files.readString(this.site("karte-morgens/index.html")), VCF_LINK);
            final String second = this.linked(Files.readString(this.site("karte-abends/index.html")), VCF_LINK);
            assertThat(first).isNotEqualTo(second);
            // as the block opening-hours writes them; comma and semicolon escaped (RFC 2426 section 4)
            // unfolded: a long line goes on on the next (RFC 2425 section 5.8.1)
            assertThat(Files.readString(this.site(first)).replace("\r\n ", "")).contains("NOTE:Öffnungszeiten: Montag 08:00–12:00\\, 15:00–18:00\\; Dienstag 09:00–13:00\r\n");
            assertThat(Files.readString(this.site(second))).contains("NOTE:Öffnungszeiten: Freitag 17:00–20:00\r\n");
        } finally {
            given().when().delete(PAGES + "/" + morning).then().statusCode(204);
            given().when().delete(PAGES + "/" + evening).then().statusCode(204);
        }
    }

    @Test
    void withoutHoursOnThePageTheFootersAreTakenWithoutThemNone() throws IOException {
        final String id = this.created(Map.of("name", "Praxis Sonne"));
        // a footer without hours
        TestSettings.put(FooterJson.PUBLISHED, """
                {"blocks": [{"id": "t", "type": "footer-text", "data": {}, "options": {}}], "legal": {}}""");
        final String hoursPage = this.publishedPage("karte-zeiten", List.of(hours(List.of(Map.of("day", "wed", "from", "08:00", "to", "12:00")))));
        final String page = this.publishedPage("karte-fuss", List.of(this.box(id)));
        try {
            // the footer shows no hours: the card has none
            assertThat(Files.readString(this.site(this.linked(Files.readString(this.site("karte-fuss/index.html")), VCF_LINK)))).doesNotContain("NOTE");

            TestSettings.put(FooterJson.PUBLISHED, """
                    {"blocks": [{"id": "h", "type": "footer-hours", "data": {}, "options": {}}], "legal": {}}""");
            given().when().post(PAGES + "/" + page + "/publish").then().statusCode(200);
            final String html = Files.readString(this.site("karte-fuss/index.html"));
            // the same hours as the footer of the page shows
            final String card = Files.readString(this.site(this.linked(html, VCF_LINK)));
            assertThat(card).contains(HOURS);
            final int day = card.indexOf(HOURS) + HOURS.length();
            final String note = card.substring(day, card.indexOf(' ', day));
            assertThat(html.substring(html.indexOf("cayu-footer__hours"))).contains(note);
        } finally {
            TestSettings.remove(FooterJson.PUBLISHED);
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
            given().when().delete(PAGES + "/" + hoursPage).then().statusCode(204);
        }
    }

    @Test
    void withoutTheOptionThereIsNothingOfIt() throws IOException {
        final String id = this.created(Map.of("name", "Praxis Sonne", "email", "praxis@example.org"));
        final String page = this.publishedPage("karte-aus", Map.of(ContactField.ADDRESS, id), Map.of());
        try {
            assertThat(this.site("vcard")).doesNotExist();
            final String html = Files.readString(this.site("karte-aus/index.html"));
            assertThat(html).contains("praxis@example.org").doesNotContain("vcard").doesNotContain("cayu-contact__qr");
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
    }

    @Test
    void theEditorShowsBothWithoutFilesAndTheNameOfTheWebsiteWithoutOneOfItsOwn() {
        final String id = this.created(Map.of("city", "Musterstadt", "email", "info@example.org"));
        final String page = this.page("karte-vorschau", Map.of(ContactField.ADDRESS, id), Map.of(ContactField.SHOW_QR, true));
        try {
            final String html = given().queryParam("view", "de").when().get(PAGES + "/" + page + "/preview").then().statusCode(200).extract().asString();
            assertThat(html).contains("src=\"data:image/svg+xml;base64,").contains("action=\"" + VCARD_DATA);
            final String encoded = html.substring(html.indexOf(VCARD_DATA) + VCARD_DATA.length());
            final String card = new String(Base64.getDecoder().decode(encoded.substring(0, encoded.indexOf('"'))), StandardCharsets.UTF_8);
            assertThat(card).contains("EMAIL;TYPE=INTERNET:info@example.org\r\n").doesNotContain("TEL");
            // no name of its own: the card and the alt text take the website's
            final String siteName = card.substring(card.indexOf(FULL_NAME) + FULL_NAME.length(), card.indexOf("\r\n", card.indexOf(FULL_NAME)));
            assertThat(siteName).isNotBlank();
            assertThat(html).contains("alt=\"QR-Code: Kontakt von ");
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
    }

    private String created(final Map<String, Object> address) {
        return given().contentType(ContentType.JSON).body(address).when().post(TestAddresses.ADDRESSES).then().statusCode(201).extract().path("id");
    }

    private String page(final String slug, final Map<String, Object> data, final Map<String, Object> options) {
        return this.page(slug, List.of(Map.of("type", ContactField.BLOCK, "id", "k1", "data", data, "options", options)));
    }

    private String page(final String slug, final List<Map<String, Object>> blocks) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", blocks)))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private String publishedPage(final String slug, final Map<String, Object> data, final Map<String, Object> options) {
        return this.publishedPage(slug, List.of(Map.of("type", ContactField.BLOCK, "id", "k1", "data", data, "options", options)));
    }

    private String publishedPage(final String slug, final List<Map<String, Object>> blocks) {
        final String id = this.page(slug, blocks);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        return id;
    }

    /** A contact box with a QR code of this address. */
    private Map<String, Object> box(final String address) {
        return Map.of("type", ContactField.BLOCK, "id", "k1", "data", Map.of(ContactField.ADDRESS, address), "options", Map.of(ContactField.SHOW_QR, true));
    }

    private static Map<String, Object> hours(final List<Map<String, String>> days) {
        return Map.of("type", "opening-hours", "id", "o1", "data", Map.of("days", days), "options", Map.of());
    }

    /** The file a link of the page leads to (its path below the website): {@code href="/vcard/….vcf"}. */
    private String linked(final String html, final String start) {
        final int at = html.indexOf(start) + start.length() - "vcard/".length();
        assertThat(html.indexOf(start)).as("link " + start).isNotNegative();
        return html.substring(at, html.indexOf('"', at));
    }

    private Path site(final String file) {
        return this.siteConfig.dir().toAbsolutePath().resolve("current/" + file);
    }
}
