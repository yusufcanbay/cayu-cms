package de.cayu.cms.core.country.boundary;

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
 * @param addressOrder how a postal address is written: "10115 Berlin" or "Springfield, IL 62701"
 */
public record CountryDto(
        @NotNull @Size(min = 2, max = 2) String code,
        @NotNull @Size(min = 1, max = 20) Map<@NotNull @Pattern(regexp = Languages.LANGUAGE_PATTERN) String, @NotBlank @Size(max = 100) String> name,
        @NotNull @Valid Phone phone,
        @NotNull AddressOrder addressOrder,
        @NotNull @Valid SignLanguage signLanguage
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
}
