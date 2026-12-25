package de.cayu.cms.core.country.boundary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * How the website shows what depends on its country: phone links, the order of a postal address, the time zone of its day and, with
 * the language of a page, how dates and times are written. Chosen in the admin from a list of all countries — CaYu suggests the
 * values ({@code countries.json}), the people of the website may change them. The law, legal pages and the like are
 * up to them; the templates only suggest. The name of the country is not stored: the admin shows it in its language.
 *
 * @param code         ISO 3166 code of the country ("DE", "AT", "US"), checked against the known ones by the service
 * @param addressOrder how a postal address is written: "10115 Berlin" or "Springfield, IL 62701"
 * @param timeZone     where the website's day changes ("Europe/Berlin", "America/New_York") — today's events, the date of a post, the new day;
 *                     checked against the known ones by the service. A new website gets the one given at the installation.
 */
public record CountryDto(
        @NotNull @Size(min = CountryDto.CODE_LENGTH, max = CountryDto.CODE_LENGTH) String code,
        @NotNull @Valid Phone phone,
        @NotNull AddressOrder addressOrder,
        @NotNull @Size(max = CountryDto.MAX_TIME_ZONE) String timeZone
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

    /** Letters of a country code (ISO 3166-1 alpha-2). */
    public static final int CODE_LENGTH = 2;

    /** Longest name of a time zone (characters) — the longest of the IANA list has about half. */
    public static final int MAX_TIME_ZONE = 64;
}
