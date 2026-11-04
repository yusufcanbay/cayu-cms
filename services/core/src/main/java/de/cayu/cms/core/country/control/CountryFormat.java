package de.cayu.cms.core.country.control;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.country.boundary.CountryDto;

/**
 * The format of a country file ({@code "format": "cayu-country", "version": n}) — passed on between installations and
 * read again later, also by a newer CaYu. A change of the format raises {@link #VERSION} and adds a step that brings
 * older files up to now (none yet). A file of a newer version is refused (update CaYu first), one with a mistake
 * names the field — never read half.
 */
public final class CountryFormat {

    public static final String FORMAT = "cayu-country";
    public static final int VERSION = 1;
    private static final String FORMAT_FIELD = "format";
    private static final String VERSION_FIELD = "version";
    /** A file that is no country file at all. */
    private static final String NOT_A_COUNTRY_FILE = "country.notACountryFile";
    /** A country with a mistake — the field in {@link #FIELD}. */
    private static final String INVALID = "country.invalid";
    /** The field with the mistake in the error ({@code {{field}}}). */
    private static final String FIELD = "field";
    private static final ObjectMapper STRICT = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());

    private CountryFormat() {
    }

    /** The file of a country: format and version first, then the country. */
    public static ObjectNode file(final ObjectMapper mapper, final CountryDto country) {
        final ObjectNode file = mapper.createObjectNode().put(FORMAT_FIELD, FORMAT).put(VERSION_FIELD, VERSION);
        final ObjectNode values = mapper.valueToTree(country);
        file.setAll(values);
        return file;
    }

    /** The country of a file, checked like the form of the admin — a mistake is a 400 that names it. */
    public static CountryDto read(final JsonNode file, final Validator validator) {
        if (!file.isObject() || !FORMAT.equals(file.path(FORMAT_FIELD).asText())) {
            throw ApiErrors.badRequest(NOT_A_COUNTRY_FILE);
        }
        final int version = file.path(VERSION_FIELD).asInt(0);
        if (version > VERSION) {
            throw ApiErrors.badRequest("country.newerFile", Map.of(VERSION_FIELD, String.valueOf(version)));
        }
        if (version < 1) {
            throw ApiErrors.badRequest(NOT_A_COUNTRY_FILE);
        }
        final ObjectNode values = file.deepCopy();
        values.remove(FORMAT_FIELD);
        values.remove(VERSION_FIELD);
        final CountryDto country = convert(values);
        check(country, validator);
        return country;
    }

    /** The form of the admin and a file follow the same rules; the ISO code is checked here (no list in a regex). */
    public static void check(final CountryDto country, final Validator validator) {
        final Set<ConstraintViolation<CountryDto>> violations = validator.validate(country);
        final ConstraintViolation<CountryDto> first = violations.stream()
                .min(Comparator.comparing(violation -> violation.getPropertyPath().toString())).orElse(null);
        if (first != null) {
            throw ApiErrors.badRequest(INVALID, Map.of(FIELD, first.getPropertyPath().toString()));
        }
        if (!COUNTRIES.contains(country.code())) {
            throw ApiErrors.badRequest(INVALID, Map.of(FIELD, "code"));
        }
        final long laws = country.jurisdictions().stream().map(CountryDto.Jurisdiction::key).distinct().count();
        if (laws != country.jurisdictions().size()) {
            throw ApiErrors.badRequest(INVALID, Map.of(FIELD, "jurisdictions"));
        }
        final long pages = country.legalPages().stream().map(CountryDto.LegalPage::key).distinct().count();
        if (pages != country.legalPages().size()) {
            throw ApiErrors.badRequest(INVALID, Map.of(FIELD, "legalPages"));
        }
    }

    private static CountryDto convert(final ObjectNode values) {
        try {
            return STRICT.treeToValue(values, CountryDto.class);
        } catch (final com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException exception) {
            // the reason only for the log of the caller: the admin is told which file is broken, not Jackson's words
            final String field = exception instanceof final com.fasterxml.jackson.databind.JsonMappingException mapping && !mapping.getPath().isEmpty()
                    ? mapping.getPath().getLast().getFieldName() : null;
            throw ApiErrors.badRequest(INVALID, field == null ? null : Map.of(FIELD, field));
        }
    }
}
