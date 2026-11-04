package de.cayu.cms.core.country;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Countries for tests: the USA, with all that differs from Germany (no trunk prefix, city before postal code). */
public final class TestCountries {

    private TestCountries() {
    }

    /** A new map each time, so a test may change it. */
    public static Map<String, Object> usa() {
        final Map<String, Object> country = new HashMap<>();
        country.put("code", "US");
        country.put("name", Map.of("en", "United States"));
        country.put("phone", Map.of("countryCode", "+1", "trunkPrefix", ""));
        country.put("addressOrder", "CITY_FIRST");
        country.put("signLanguage", Map.of("abbreviation", "ASL", "name", Map.of("en", "American Sign Language"), "slug", Map.of("en", "sign-language")));
        // no page the law asks for before a website goes online; a statement only voluntarily
        country.put("legalPages", List.of());
        country.put("jurisdictions", List.of(Map.of("key", "voluntary", "name", Map.of("en", "Voluntary (ADA, Section 508)"), "required", false,
                "law", Map.of("en", "<p>{organisation}</p><p>We want everyone to be able to use our website (WCAG 2.2, level AA).</p>"))));
        return country;
    }
}
