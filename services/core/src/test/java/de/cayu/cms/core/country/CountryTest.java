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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

@QuarkusTest
@TestSecurity(user = "test-admin", roles = "ADMIN")
class CountryTest {

    private static final String COUNTRY = "/api/admin/settings/country";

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
    }
}
