package de.cayu.cms.core.country.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;

import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;

import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.country.boundary.CountryDto;

/**
 * The countries that come with CaYu: {@code countries/index.json} + {@code countries/<code>.json}, read like an uploaded
 * file — a broken one stops the start. The first is what a website has before anything is chosen.
 */
@Startup
@ApplicationScoped
public class BuiltInCountries {

    private static final String DIRECTORY = "countries/";

    @Inject
    ObjectMapper objectMapper;

    @Inject
    Validator validator;

    private final Map<String, CountryDto> countries = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        final List<String> keys = Resources.readJson(this.objectMapper, DIRECTORY + "index.json", new TypeReference<>() {
        });
        for (final String key : keys) {
            final JsonNode file = Resources.readJson(this.objectMapper, DIRECTORY + key + ".json", new TypeReference<>() {
            });
            final CountryDto country = CountryFormat.read(file, this.validator);
            this.countries.put(country.code(), country);
        }
        Log.infof("%d countries loaded: %s", this.countries.size(), this.countries.keySet());
    }

    /** By ISO code, in the order of the index. */
    public Map<String, CountryDto> all() {
        return this.countries;
    }

    public Optional<CountryDto> find(final String code) {
        return Optional.ofNullable(this.countries.get(code));
    }

    /** The country of a website that has chosen none. */
    public CountryDto fallback() {
        return this.countries.values().iterator().next();
    }
}
