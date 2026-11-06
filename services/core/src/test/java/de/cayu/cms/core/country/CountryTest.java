package de.cayu.cms.core.country;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

import de.cayu.cms.core.publish.control.SiteClock;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CountryTest {

    private static final String COUNTRY = "/api/admin/settings/country";

    @Inject
    SiteClock siteClock;

    @BeforeEach
    @AfterEach
    void germany() {
        given().contentType(ContentType.JSON).body(TestCountries.germany()).when().put(COUNTRY).then().statusCode(200);
    }

    @Test
    void everyCountryCanBeChosenWithWhatCayuSuggests() {
        final List<Map<String, Object>> choices = given().when().get(COUNTRY + "/choices").then().statusCode(200).extract().path("$");
        assertThat(choices).hasSizeGreaterThan(200);
        given().when().get(COUNTRY + "/choices").then()
                .body("find { it.code == 'AT' }.suggestion.phone.countryCode", is("+43"))
                .body("find { it.code == 'GB' }.suggestion.addressOrder", is("CITY_FIRST"))
                .body("find { it.code == 'US' }.suggestion.phone.trunkPrefix", is(""))
                // the main time zone of the country first; the USA have many
                .body("find { it.code == 'AT' }.suggestion.timeZone", is("Europe/Vienna"))
                .body("find { it.code == 'US' }.timeZones[0]", is("America/New_York"))
                .body("find { it.code == 'US' }.timeZones", hasItem("America/Chicago"))
                // nothing suggested where CaYu is not sure — the people fill it in
                .body("find { it.code == 'JP' }.suggestion", nullValue());
    }

    @Test
    void theChoiceIsSavedAsFilledIn() {
        given().when().get(COUNTRY).then().statusCode(200).body("code", is("DE")).body("phone.countryCode", is("+49"));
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
        final Map<String, Object> wrongZone = TestCountries.usa();
        wrongZone.put("timeZone", "America/Gotham");
        given().contentType(ContentType.JSON).body(wrongZone).when().put(COUNTRY).then().statusCode(400)
                .body("code", is("country.invalid")).body("details.field", is("timeZone"));
    }

    /** The time zone saved with the country is the one of the website's day at once — no restart. */
    @Test
    void theTimeZoneOfTheCountryIsTheOneOfTheDay() {
        assertThat(this.siteClock.zone()).isEqualTo(ZoneId.of("Europe/Berlin"));
        final Map<String, Object> tokyo = TestCountries.usa();
        tokyo.put("timeZone", "Asia/Tokyo");
        given().contentType(ContentType.JSON).body(tokyo).when().put(COUNTRY).then().statusCode(200).body("timeZone", is("Asia/Tokyo"));
        assertThat(this.siteClock.zone()).isEqualTo(ZoneId.of("Asia/Tokyo"));
        assertThat(this.siteClock.today()).isEqualTo(LocalDate.now(ZoneId.of("Asia/Tokyo")));
        given().when().get(COUNTRY + "/time-zones").then().statusCode(200).body("all", hasItems("Europe/Berlin", "Asia/Tokyo", "America/Chicago"));
    }
}
