package de.cayu.cms.core.country.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The country of the website (site setting {@value #KEY}): how it shows what depends on it — phone links that work from
 * abroad, the order of a postal address, dates and times. Chosen in the admin from all countries, with what CaYu
 * suggests for it (CountrySuggestions); without a choice Germany counts.
 */
@ApplicationScoped
public class CountryService {

    public static final String KEY = "country";
    /** The field with the mistake in the error ({@code {{field}}}). */
    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    CountrySuggestions suggestions;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    Validator validator;

    @Inject
    SiteClock siteClock;

    /** A country for the choice, with what CaYu suggests for it (null where it has nothing) and its time zones, the main one first. */
    public record Choice(String code, CountryDto suggestion, List<String> timeZones) {
    }

    /** The zones to choose from: those of every country (time zone database), and the one the website has if it is no such place ("UTC"). */
    public record TimeZones(List<String> all) {
    }

    @WithSession
    public Uni<CountryDto> current() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(this::toCountry);
    }

    /** The country of a stored setting, or the fallback without one (also for the website, in the caller's session). */
    public CountryDto toCountry(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            return this.suggestions.fallback();
        }
        return this.objectMapper.convertValue(setting.getValue(), CountryDto.class);
    }

    /** Every country (ISO 3166) — the admin shows their names in its language. */
    public List<Choice> choices() {
        final List<Choice> choices = new ArrayList<>();
        for (final String code : COUNTRIES) {
            final CountryDto suggestion = this.suggestions.find(code).orElse(null);
            choices.add(new Choice(code, suggestion, this.suggestions.timeZones(code)));
        }
        choices.sort(Comparator.comparing(Choice::code));
        return choices;
    }

    public TimeZones timeZones() {
        final SortedSet<String> all = new TreeSet<>(this.suggestions.allTimeZones());
        all.add(this.siteClock.zone().getId());
        return new TimeZones(List.copyOf(all));
    }

    /** The country as chosen and filled in in the admin. */
    public Uni<CountryDto> save(final CountryDto country) {
        final List<String> problems = problems(country, this.validator);
        if (!problems.isEmpty()) {
            throw ApiErrors.badRequest("country.invalid", Map.of(ErrorDto.FIELD, problems.getFirst()));
        }
        // the clock only once the country is stored: if storing fails, the website keeps its day
        return this.store(country).invoke(_ -> this.siteClock.use(country.timeZone()));
    }

    /** The fields of a country that break a rule, first in the order of their names — the ISO code checked here too. */
    static List<String> problems(final CountryDto country, final Validator validator) {
        final Set<ConstraintViolation<CountryDto>> violations = validator.validate(country);
        final List<String> fields = new ArrayList<>(violations.stream().map(violation -> violation.getPropertyPath().toString()).sorted().toList());
        if (country.code() != null && !COUNTRIES.contains(country.code())) {
            fields.addFirst("code");
        }
        if (country.timeZone() != null && !ZoneId.getAvailableZoneIds().contains(country.timeZone())) {
            fields.add("timeZone");
        }
        return fields;
    }

    @WithTransaction
    Uni<CountryDto> store(final CountryDto country) {
        final JsonNode value = this.objectMapper.valueToTree(country);
        return this.siteSettingRepository.upsert(KEY, value)
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(_ -> Log.infof("country of the website saved: %s, time zone %s", country.code(), country.timeZone()))
                .map(this::toCountry);
    }
}
