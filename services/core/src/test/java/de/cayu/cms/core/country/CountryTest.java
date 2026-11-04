package de.cayu.cms.core.country;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CountryTest {

    private static final String COUNTRY = "/api/admin/settings/country";

    @BeforeEach
    @AfterEach
    void germany() {
        given().when().put(COUNTRY + "/built-in/DE").then().statusCode(200);
    }

    @Test
    void germanyComesWithCaYu() {
        given().when().get(COUNTRY + "/built-in").then().statusCode(200).body("code", hasItem("DE"));
        given().when().get(COUNTRY).then().statusCode(200)
                .body("code", is("DE"))
                .body("phone.countryCode", is("+49"))
                .body("addressOrder", is("POSTAL_CODE_FIRST"))
                .body("signLanguage.abbreviation", is("DGS"));
        given().when().put(COUNTRY + "/built-in/XX").then().statusCode(404);
    }

    @Test
    void theFormSavesTheCountry() {
        given().contentType(ContentType.JSON).body(TestCountries.usa()).when().put(COUNTRY).then().statusCode(200)
                .body("code", is("US")).body("addressOrder", is("CITY_FIRST"));
        given().when().get(COUNTRY).then().statusCode(200).body("phone.countryCode", is("+1")).body("phone.trunkPrefix", is(""));
    }

    @Test
    void mistakesNameTheField() {
        final Map<String, Object> wrongCode = TestCountries.usa();
        wrongCode.put("code", "XX");
        given().contentType(ContentType.JSON).body(wrongCode).when().put(COUNTRY).then().statusCode(400)
                .body("code", is("country.invalid")).body("details.field", is("code"));
        final Map<String, Object> wrongPhone = TestCountries.usa();
        wrongPhone.put("phone", Map.of("countryCode", "1", "trunkPrefix", ""));
        given().contentType(ContentType.JSON).body(wrongPhone).when().put(COUNTRY).then().statusCode(400);
    }

    @Test
    void theFileGoesOutAndComesBackChecked() {
        final String file = given().when().get(COUNTRY + "/file").then().statusCode(200)
                .header("Content-Disposition", containsString("cayu-country-de.json"))
                .body("format", is("cayu-country")).body("version", is(1)).body("code", is("DE"))
                .extract().asString();
        given().contentType(ContentType.JSON).body(file).when().post(COUNTRY + "/file").then().statusCode(200).body("code", is("DE"));

        final Map<String, Object> us = TestCountries.usa();
        us.put("format", "cayu-country");
        us.put("version", 1);
        given().contentType(ContentType.JSON).body(us).when().post(COUNTRY + "/file").then().statusCode(200).body("code", is("US"));
    }

    @Test
    void wrongFilesAreRefusedWithAReason() {
        final Map<String, Object> newer = TestCountries.usa();
        newer.put("format", "cayu-country");
        newer.put("version", 99);
        given().contentType(ContentType.JSON).body(newer).when().post(COUNTRY + "/file").then().statusCode(400)
                .body("code", is("country.newerFile")).body("details.version", is("99"));
        given().contentType(ContentType.JSON).body(Map.of("format", "cayu-site-template", "version", 1)).when().post(COUNTRY + "/file")
                .then().statusCode(400).body("code", is("country.notACountryFile"));
        given().contentType(ContentType.JSON).body(Map.of("format", "cayu-country")).when().post(COUNTRY + "/file")
                .then().statusCode(400).body("code", is("country.notACountryFile"));
        final Map<String, Object> unknown = TestCountries.usa();
        unknown.put("format", "cayu-country");
        unknown.put("version", 1);
        unknown.put("currency", "USD");
        given().contentType(ContentType.JSON).body(unknown).when().post(COUNTRY + "/file").then().statusCode(400)
                .body("code", is("country.invalid")).body("details.field", is("currency"));
        final Map<String, Object> missing = TestCountries.usa();
        missing.remove("phone");
        missing.put("format", "cayu-country");
        missing.put("version", 1);
        given().contentType(ContentType.JSON).body(missing).when().post(COUNTRY + "/file").then().statusCode(400)
                .body("code", is("country.invalid")).body("details.field", is("phone"));
        given().when().get(COUNTRY).then().body("code", is("DE"));
    }

    @Test
    void lawsAreCheckedAndTheirTextsCleaned() {
        final Map<String, Object> twice = TestCountries.usa();
        final Object law = ((List<?>) twice.get("jurisdictions")).getFirst();
        twice.put("jurisdictions", List.of(law, law));
        given().contentType(ContentType.JSON).body(twice).when().put(COUNTRY).then().statusCode(400)
                .body("code", is("country.invalid")).body("details.field", is("jurisdictions"));
        final Map<String, Object> none = TestCountries.usa();
        none.put("jurisdictions", List.of());
        given().contentType(ContentType.JSON).body(none).when().put(COUNTRY).then().statusCode(400);

        final Map<String, Object> script = TestCountries.usa();
        script.put("jurisdictions", List.of(Map.of("key", "voluntary", "name", Map.of("en", "Voluntary"), "required", false,
                "law", Map.of("en", "<p>{organisation}</p><script>alert(1)</script><p><a href=\"https://www.ada.gov/\">ADA</a></p>"))));
        given().contentType(ContentType.JSON).body(script).when().put(COUNTRY).then().statusCode(200)
                .body("jurisdictions[0].law.en", not(containsString("script")))
                .body("jurisdictions[0].law.en", containsString("<a href=\"https://www.ada.gov/\""))
                .body("jurisdictions[0].law.en", containsString("{organisation}"));
    }

    @Test
    void germanyBringsItsLawsAndLegalPages() {
        given().when().get(COUNTRY).then().statusCode(200)
                .body("jurisdictions.key", is(List.of("federal", "berlin", "voluntary")))
                .body("jurisdictions.find { it.key == 'berlin' }.schoolExemption.de", containsString("BIKTG Bln"))
                .body("legalPages.key", is(List.of("imprint", "privacy")));
    }
}
