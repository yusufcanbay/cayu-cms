package de.cayu.cms.core.map;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;

import de.cayu.cms.core.TestSettings;
import de.cayu.cms.core.publish.control.SiteConfig;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class MapAdminResourceTest {

    private static final String ADDRESS = "Hauptstraße 1, 12345 Musterstadt";

    @Inject
    SiteConfig siteConfig;

    @BeforeEach
    void enableLanguages() {
        TestSettings.siteWithLanguages();
    }

    @Test
    void mapPictureIsMadeOnceAndKeptAsMedium() {
        final int tilesBefore = FakeOsmClient.TILES.get();
        final JsonPath map = this.create(ADDRESS).then().statusCode(201)
                .body("lat", is(52.52f)).body("lon", is(13.405f))
                .extract().jsonPath();

        given().when().get("/api/admin/media/" + map.getString("mediaId")).then().statusCode(200)
                .body("mimeType", is("image/jpeg"))
                .body("width", is(960)).body("height", is(540))
                .body("fileName", startsWith("karte-hauptstrasse-1-12345-musterstadt"))
                .body("altTexts.de", is("Landkarte: Lage von " + ADDRESS));
        assertThat(FakeOsmClient.TILES.get() - tilesBefore).isBetween(12, 20);
    }

    @Test
    void fileOfAMapIsNamedInTheLanguageOfThePage() {
        final String mediaId = this.create(ADDRESS, "en").then().statusCode(201).extract().path("mediaId");
        given().when().get("/api/admin/media/" + mediaId).then().statusCode(200)
                .body("fileName", startsWith("map-hauptstrasse-1-12345-musterstadt"))
                .body("altTexts.en", is("Map: location of " + ADDRESS));
    }

    @Test
    void unknownAddressAndUnreachableServerAreReported() {
        this.create("Nirgendwo 99").then().statusCode(400).body("code", is("map.notFound"));
        this.create("Offline 1, Musterstadt").then().statusCode(503).body("code", is("map.unavailable"));
        this.create(" ").then().statusCode(400);
    }

    @Test
    void websiteShowsPictureRouteAndAttribution() throws IOException {
        final JsonPath map = this.create(ADDRESS).then().statusCode(201).extract().jsonPath();
        final Map<String, Object> translation = new HashMap<>();
        translation.put("slug", "karte-test");
        translation.put("title", "Anfahrt");
        final String id = given().contentType(ContentType.JSON)
                .body(Map.of("type", "PAGE", "translations", Map.of("de", translation), "content", Map.of("blocks", List.of(
                        Map.of("type", "map", "id", "m1", "data", Map.of(
                                "address", ADDRESS, "map", map.getString("mediaId"),
                                "lat", map.getDouble("lat"), "lon", map.getDouble("lon"))),
                        // the same with the route in a new tab
                        Map.of("type", "map", "id", "m2", "options", Map.of("routeInNewTab", true), "data", Map.of(
                                "address", ADDRESS, "lat", map.getDouble("lat"), "lon", map.getDouble("lon")))))))
                .when().post("/api/admin/pages").then().statusCode(201).extract().path("id");
        given().when().post("/api/admin/pages/" + id + "/publish").then().statusCode(200);

        final String html = Files.readString(this.siteConfig.dir().toAbsolutePath()
                .resolve("current/karte-test/index.html"), StandardCharsets.UTF_8);
        assertThat(html).contains("alt=\"Landkarte: Lage von " + ADDRESS + "\"");
        assertThat(html).contains("src=\"/media/" + map.getString("mediaId") + "/karte-hauptstrasse-1-12345-musterstadt.jpg\"");
        assertThat(html).contains("<a class=\"cayu-map__route\" href=\"https://www.openstreetmap.org/directions?route=%3B52.52%2C13.405\">Route planen</a>");
        // chosen in the block: a new tab, and screen readers are told so
        assertThat(html).contains("<a class=\"cayu-map__route\" href=\"https://www.openstreetmap.org/directions?route=%3B52.52%2C13.405\" target=\"_blank\""
                + " rel=\"noopener\">Route planen<span class=\"cayu-visually-hidden\"> (öffnet in neuem Tab)</span></a>");
        assertThat(html).contains("© <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap-Mitwirkende</a>");
        // nothing on the page loads from OpenStreetMap
        assertThat(html).doesNotContain("tile.openstreetmap.org").doesNotContain("<script").doesNotContain("<iframe");
    }

    private io.restassured.response.Response create(final String address) {
        return this.create(address, "de");
    }

    private io.restassured.response.Response create(final String address, final String language) {
        return given().contentType(ContentType.JSON).body(Map.of("address", address, "language", language))
                .when().post("/api/admin/maps");
    }
}
