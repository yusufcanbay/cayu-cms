package de.cayu.cms.core.country.control;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
    /** The time zones of each country, the main one first — written by scripts/generate-country-time-zones.mjs from the time zone database. */
    private static final String TIME_ZONES = "country-time-zones.json";
    private static final String TIME_ZONE = "timeZone";
    private static final String GERMANY = "DE";
    private static final String CODE = "code";

    @Inject
    ObjectMapper objectMapper;

    @Inject
    Validator validator;

    private final Map<String, CountryDto> suggestions = new TreeMap<>();
    private final Map<String, List<String>> timeZones = new TreeMap<>();

    @PostConstruct
    void load() {
        this.loadTimeZones();
        final Map<String, JsonNode> lines = Resources.readJson(this.objectMapper, FILE, new TypeReference<>() {
        });
        lines.forEach((code, line) -> {
            if (code.startsWith("_")) {
                // "_comment": what the file is, for those who add a country
                return;
            }
            final ObjectNode values = line.deepCopy();
            values.put(CODE, code);
            // the main zone of the country, as the time zone database names it first
            final List<String> zones = this.timeZones(code);
            if (!zones.isEmpty()) {
                values.put(TIME_ZONE, zones.getFirst());
            }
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

    /** Every zone is one the JDK knows — a newer one of the time zone database than the JDK has stops the start (and so every test). */
    private void loadTimeZones() {
        final Map<String, JsonNode> lines = Resources.readJson(this.objectMapper, TIME_ZONES, new TypeReference<>() {
        });
        final Set<String> known = ZoneId.getAvailableZoneIds();
        lines.forEach((code, zones) -> {
            if (code.startsWith("_")) {
                // "_comment": where the file comes from
                return;
            }
            final List<String> names = new ArrayList<>();
            zones.forEach(zone -> names.add(zone.asText()));
            final List<String> unknown = names.stream().filter(name -> !known.contains(name)).toList();
            if (!unknown.isEmpty()) {
                throw new IllegalStateException(TIME_ZONES + ": time zones of " + code + " the JDK does not know: " + unknown);
            }
            this.timeZones.put(code, List.copyOf(names));
        });
    }

    /** The time zones of a country, the main one first; empty if the time zone database has none for it. */
    public List<String> timeZones(final String code) {
        return this.timeZones.getOrDefault(code, List.of());
    }

    /** All of them, of every country. */
    public List<String> allTimeZones() {
        return this.timeZones.values().stream().flatMap(List::stream).toList();
    }

    public Optional<CountryDto> find(final String code) {
        return Optional.ofNullable(this.suggestions.get(code));
    }

    /** The country of a website that has chosen none. */
    public CountryDto fallback() {
        return this.suggestions.get(GERMANY);
    }
}
