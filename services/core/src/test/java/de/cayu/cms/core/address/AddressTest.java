package de.cayu.cms.core.address;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

/**
 * The addresses of the website: typed once, shown by every contact box that names one — changed once, changed everywhere, at once online.
 */
@QuarkusTest
@TestSecurity(user = "test-editor", roles = "EDITOR")
class AddressTest {

    private static final String ADDRESSES = TestAddresses.ADDRESSES;
    private static final String PAGES = "/api/admin/pages";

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
    void changedOnceItIsChangedOnEveryPageThatShowsIt() throws IOException {
        given().when().get(ADDRESSES).then().statusCode(200).body("$", empty());
        final String main = given().contentType(ContentType.JSON).body(Map.of("name", " Praxis Sonne ", "street", "Lindenweg 3", "postalCode", "12345",
                        "city", "Musterstadt", "phone", "030 123456", "email", ""))
                .when().post(ADDRESSES).then().statusCode(201).body("main", is(true)).body("name", is("Praxis Sonne")).body("email", nullValue())
                .extract().path("id");
        final String start = this.publishedPage("adressen-start", Map.of("type", "contact-box", "id", "k1", "data", Map.of()));
        final String contact = this.publishedPage("adressen-kontakt", Map.of("type", "contact-box", "id", "k1", "data", Map.of("address", main)));
        try {
            assertThat(this.read("adressen-start")).contains("Lindenweg 3");
            given().when().get(ADDRESSES).then().body("[0].pages", containsInAnyOrder(start, contact));

            given().contentType(ContentType.JSON).body(Map.of("name", "Praxis Sonne", "street", "Rosenweg 8", "postalCode", "12345", "city", "Musterstadt"))
                    .when().put(ADDRESSES + "/" + main).then().statusCode(200).body("street", is("Rosenweg 8")).body("phone", nullValue())
                    // the answer names the pages, as the list does: the admin says from it whether the address may go
                    .body("pages", containsInAnyOrder(start, contact));
            // online at once, on both pages — without publishing them again
            assertThat(this.read("adressen-start")).contains("Rosenweg 8").doesNotContain("Lindenweg 3");
            assertThat(this.read("adressen-kontakt")).contains("Rosenweg 8").doesNotContain("030 123456");

            // shown on a page: it stays
            given().when().delete(ADDRESSES + "/" + main).then().statusCode(409).body("code", is("address.inUse"));
        } finally {
            given().when().delete(PAGES + "/" + start).then().statusCode(204);
            given().when().delete(PAGES + "/" + contact).then().statusCode(204);
        }
        // shown nowhere any more: it may go
        given().when().delete(ADDRESSES + "/" + main).then().statusCode(204);
        given().when().get(ADDRESSES).then().body("$", empty());
    }

    @Test
    void aSecondAddressIsShownWhereItIsChosenAndTheNextOneIsMainWhenTheFirstGoes() throws IOException {
        final String first = this.created(Map.of("name", "Praxis Sonne", "city", "Musterstadt"));
        final String branch = this.created(Map.of("name", "Zweigpraxis Nord", "city", "Nordstadt"));
        given().when().get(ADDRESSES).then().body("name", contains("Praxis Sonne", "Zweigpraxis Nord")).body("main", contains(true, false));
        final String page = this.publishedPage("adressen-zweig", Map.of("type", "contact-box", "id", "k1", "data", Map.of("address", branch)));
        try {
            assertThat(this.read("adressen-zweig")).contains("Zweigpraxis Nord").doesNotContain("Praxis Sonne</span>");
            // the main one is shown nowhere: it may go, the branch is the main address then
            given().when().delete(ADDRESSES + "/" + first).then().statusCode(204);
            given().when().get(ADDRESSES).then().body("name", contains("Zweigpraxis Nord")).body("[0].main", is(true));
        } finally {
            given().when().delete(PAGES + "/" + page).then().statusCode(204);
        }
    }

    @Test
    void anAddressIsCheckedLikeTheBasicsOfATemplate() {
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis", "phone", "keine Nummer")).when().post(ADDRESSES).then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis", "email", "praxis@localhost")).when().post(ADDRESSES).then().statusCode(400);
        given().contentType(ContentType.JSON).body(Map.of("name", "Zwei\nZeilen")).when().post(ADDRESSES).then().statusCode(400);
        final String unknown = UUID.randomUUID().toString();
        given().contentType(ContentType.JSON).body(Map.of("name", "Praxis")).when().put(ADDRESSES + "/" + unknown).then().statusCode(404);
        given().when().delete(ADDRESSES + "/" + unknown).then().statusCode(404);
        given().when().get(ADDRESSES).then().body("$", empty());
    }

    private String created(final Map<String, Object> address) {
        return given().contentType(ContentType.JSON).body(address).when().post(ADDRESSES).then().statusCode(201).extract().path("id");
    }

    private String publishedPage(final String slug, final Map<String, Object> block) {
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", Map.of("slug", slug, "title", slug)), "content", Map.of("blocks", List.of(block))))
                .when().post(PAGES).then().statusCode(201).extract().path("id");
        given().when().post(PAGES + "/" + id + "/publish").then().statusCode(200);
        return id;
    }

    private String read(final String slug) throws IOException {
        return Files.readString(this.siteConfig.dir().toAbsolutePath().resolve("current/" + slug + "/index.html"));
    }
}
