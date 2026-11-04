package de.cayu.cms.core.country.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;

import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;

import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.country.boundary.CountryDto;

/**
 * What CaYu suggests for a country ({@code countries.json}: one line per ISO code) — the people of a website may change
 * it. Every line is checked like the form of the admin; a broken one stops the start. Germany is what a website has
 * before anything is chosen.
 */
@Startup
@ApplicationScoped
public class CountrySuggestions {

    private static final String FILE = "countries.json";
    private static final String GERMANY = "DE";
    private static final String CODE = "code";

    @Inject
    ObjectMapper objectMapper;

    @Inject
    Validator validator;

    private final Map<String, CountryDto> suggestions = new TreeMap<>();

    @PostConstruct
    void load() {
        final Map<String, JsonNode> lines = Resources.readJson(this.objectMapper, FILE, new TypeReference<>() {
        });
        lines.forEach((code, line) -> {
            if (code.startsWith("_")) {
                // "_comment": what the file is, for those who add a country
                return;
            }
            final ObjectNode values = line.deepCopy();
            values.put(CODE, code);
            final CountryDto country = this.objectMapper.convertValue(values, CountryDto.class);
            if (!CountryService.problems(country, this.validator).isEmpty()) {
                throw new IllegalStateException(FILE + ": country " + code + " is not valid: " + CountryService.problems(country, this.validator));
            }
            this.suggestions.put(code, country);
        });
        if (!this.suggestions.containsKey(GERMANY)) {
            throw new IllegalStateException(FILE + ": Germany (DE) is missing — it is what a website has before anything is chosen");
        }
        Log.infof("country suggestions loaded: %d", this.suggestions.size());
    }

    public Optional<CountryDto> find(final String code) {
        return Optional.ofNullable(this.suggestions.get(code));
    }

    /** The country of a website that has chosen none. */
    public CountryDto fallback() {
        return this.suggestions.get(GERMANY);
    }
}
