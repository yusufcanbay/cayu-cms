package de.cayu.cms.core.country.boundary;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.boundary.PageConstraints;

/**
 * What the website takes from its country — the same in the form of the admin and in a country file
 * ({@code countries/<code>.json}, see CountryFormat). Texts per language: {@code {"de": "…", "en": "…"}}.
 *
 * @param code         ISO 3166 code of the country ("DE", "AT", "US"), checked against the known ones by the service
 * @param addressOrder  how a postal address is written: "10115 Berlin" or "Springfield, IL 62701"
 * @param legalPages    the pages a new website must have checked before it goes online (legal notice, privacy policy …)
 * @param jurisdictions the laws an accessibility statement may follow — also one that asks for no statement ({@code required} false)
 */
public record CountryDto(
        @NotNull @Size(min = 2, max = 2) String code,
        @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 100) String> name,
        @NotNull @Valid Phone phone,
        @NotNull AddressOrder addressOrder,
        @NotNull @Valid SignLanguage signLanguage,
        @NotNull @Size(max = 10) List<@NotNull @Valid LegalPage> legalPages,
        @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid Jurisdiction> jurisdictions
) {

    /**
     * {@code countryCode}: "+", then 1 to 4 digits, the first not 0 — "+49" ✓, "+1" ✓, "49" ✗, "+049" ✗.
     * {@code trunkPrefix}: what is dialled before a number within the country and left out from abroad, 0 to 2 digits —
     * "0" ✓ (Germany), "" ✓ (USA), "06" ✓ (Hungary), "+" ✗.
     */
    public record Phone(
            @NotNull @Pattern(regexp = "^\\+[1-9][0-9]{0,3}$") String countryCode,
            @NotNull @Pattern(regexp = "^[0-9]{0,2}$") String trunkPrefix
    ) {
    }

    /** Postal code before the city on one line ("10115 Berlin"), or after it ("London SW1A 1AA", "Springfield, IL 62701"). */
    public enum AddressOrder { POSTAL_CODE_FIRST, CITY_FIRST }

    /** The sign language of the country: its short name ("DGS", "ASL"), its name and the address of its page, per language. */
    public record SignLanguage(
            @NotBlank @Size(max = 10) String abbreviation,
            @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 100) String> name,
            @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String,
                    @NotBlank @Size(max = 100) @Pattern(regexp = PageConstraints.SLUG) String> slug
    ) {
    }

    /**
     * A page the law of the country asks for, found by its address in a language ("impressum", "legal-notice"): a website
     * made from a template waits for it to be checked before it goes online.
     */
    public record LegalPage(
            @NotNull @Pattern(regexp = PageConstraints.SLUG) String key,
            @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String,
                    @NotBlank @Size(max = 100) @Pattern(regexp = PageConstraints.SLUG) String> slug
    ) {
    }

    /**
     * A law an accessibility statement follows ("federal", "berlin", "voluntary"): its name for the choice, whether it asks
     * for the statement ({@code required} — then complaints go to {@code enforcement}), and its texts per language as
     * formatted text; {@code law} may name the organisation with {@code {organisation}}. {@code schoolExemption}: what
     * the statement of a school says if the law makes an exception for schools.
     */
    public record Jurisdiction(
            @NotNull @Pattern(regexp = PageConstraints.SLUG) String key,
            @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 100) String> name,
            boolean required,
            @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 5000) String> law,
            @Size(max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 100) String> enforcementHeading,
            @Size(max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 5000) String> enforcement,
            @Size(max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 5000) String> schoolExemption
    ) {

        public Jurisdiction {
            enforcementHeading = enforcementHeading != null ? enforcementHeading : Map.of();
            enforcement = enforcement != null ? enforcement : Map.of();
            schoolExemption = schoolExemption != null ? schoolExemption : Map.of();
        }
    }

    /** The text in that language, else the first there is, else null. */
    public static String textIn(final Map<String, String> texts, final String language) {
        if (texts == null || texts.isEmpty()) {
            return null;
        }
        final String text = texts.get(language);
        return text != null ? text : texts.values().iterator().next();
    }

    /** The law of that key, or null. */
    public Jurisdiction jurisdiction(final String key) {
        return this.jurisdictions.stream().filter(jurisdiction -> jurisdiction.key().equals(key)).findFirst().orElse(null);
    }
}
