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
        try {
            final String card = Files.readString(this.site("vcard/" + id + ".vcf"));
            assertThat(card).startsWith("BEGIN:VCARD\r\nVERSION:3.0\r\n")
                    .contains("FN:Müller\\, Schmidt\\; Partner\r\n")
                    .contains("ADR;TYPE=WORK:;;Lindenweg 3;Musterstadt;;12345;\r\n")
                    // from abroad too: the country's trunk prefix goes, its code comes
                    .contains("TEL;TYPE=WORK,VOICE:+4930123456\r\n")
                    .contains("URL:" + this.siteConfig.baseUrl())
                    // no e-mail typed in: no line for it
                    .doesNotContain("EMAIL")
                    .endsWith("END:VCARD\r\n");
            final String svg = Files.readString(this.site("vcard/" + id + ".svg"));
            assertThat(svg).startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ").contains("fill=\"#fff\"").contains("<path d=\"M")
                    .contains("fill=\"#000\"").endsWith("</svg>");

            final String html = Files.readString(this.site("karte-an/index.html"));
            assertThat(html).contains("src=\"/vcard/" + id + ".svg\"")
                    .contains("alt=\"QR-Code: Kontakt von Müller, Schmidt; Partner speichern\"")
                    .contains("href=\"/vcard/" + id + ".vcf\">Kontakt speichern</a>");
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
        // the box gone: so is the card, on the next publishing
        final String other = this.publishedPage("karte-weg", Map.of(ContactField.ADDRESS, id), Map.of());
        try {
            assertThat(this.site("vcard/" + id + ".vcf")).doesNotExist();
        } finally {
            given().when().delete(PAGES + "/" + other).then().statusCode(204);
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
            assertThat(html).contains("src=\"data:image/svg+xml;base64,").contains("href=\"" + VCARD_DATA);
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
        final Map<String, Object> block = Map.of("type", ContactField.BLOCK, "id", "k1", "data", data, "options", options);
        return given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", List.of(block))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
    }

    private String publishedPage(final String slug, final Map<String, Object> data, final Map<String, Object> options) {
        final String id = this.page(slug, data, options);
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        return id;
    }

    private Path site(final String file) {
        return this.siteConfig.dir().toAbsolutePath().resolve("current/" + file);
    }
}
