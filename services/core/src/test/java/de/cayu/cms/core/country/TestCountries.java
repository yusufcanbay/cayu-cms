package de.cayu.cms.core.country;

import java.util.HashMap;
import java.util.Map;

/** Countries for tests: Germany, and the USA with all that differs from it (no trunk prefix, city before postal code). */
public final class TestCountries {

    private TestCountries() {
    }

    /** Germany as CaYu suggests it — what a website has before anything is chosen. */
    public static Map<String, Object> germany() {
        return Map.of("code", "DE", "phone", Map.of("countryCode", "+49", "trunkPrefix", "0"), "addressOrder", "POSTAL_CODE_FIRST");
    }

    /** A new map each time, so a test may change it. */
    public static Map<String, Object> usa() {
        final Map<String, Object> country = new HashMap<>();
        country.put("code", "US");
        country.put("phone", Map.of("countryCode", "+1", "trunkPrefix", ""));
        country.put("addressOrder", "CITY_FIRST");
        return country;
    }
}
