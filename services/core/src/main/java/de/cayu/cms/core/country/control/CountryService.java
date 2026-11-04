package de.cayu.cms.core.country.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.component.control.RichTextSanitizer;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The country of the website (site setting {@value #KEY}): what it takes from there — phone links that work from
 * abroad, the order of a postal address, the name of its sign language. Edited in the admin, taken from a built-in
 * country or uploaded as a file; without one the first built-in counts.
 */
@ApplicationScoped
public class CountryService {

    public static final String KEY = "country";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    BuiltInCountries builtInCountries;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    Validator validator;

    @WithSession
    public Uni<CountryDto> current() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(this::toCountry);
    }

    /** The country of a stored setting, or the fallback without one (also for the website, in the caller's session). */
    public CountryDto toCountry(final SiteSetting setting) {
        if (setting == null || setting.getValue() == null) {
            return this.builtInCountries.fallback();
        }
        return this.objectMapper.convertValue(setting.getValue(), CountryDto.class);
    }

    /** The country as filled in in the admin. */
    public Uni<CountryDto> save(final CountryDto country) {
        CountryFormat.check(country, this.validator);
        return this.store(country);
    }

    /** One of the countries that come with CaYu, as it is there. */
    public Uni<CountryDto> takeBuiltIn(final String code) {
        final CountryDto country = this.builtInCountries.find(code).orElseThrow(NotFoundException::new);
        return this.store(country);
    }

    /** A country file, checked like the form. */
    public Uni<CountryDto> upload(final JsonNode file) {
        final CountryDto country = CountryFormat.read(file, this.validator);
        return this.store(country);
    }

    /** The country of the website as a file — to pass on, or to start the file of another country from. */
    public Uni<ObjectNode> file() {
        return this.current().map(country -> CountryFormat.file(this.objectMapper, country));
    }

    @WithTransaction
    Uni<CountryDto> store(final CountryDto given) {
        final CountryDto country = sanitized(given);
        final JsonNode value = this.objectMapper.valueToTree(country);
        final Uni<SiteSetting> existing = this.siteSettingRepository.findById(KEY);
        return existing.flatMap(found -> {
            final SiteSetting setting = found != null ? found : new SiteSetting();
            setting.setKey(KEY);
            setting.setValue(value);
            final Uni<SiteSetting> saved = found != null ? Uni.createFrom().item(setting) : this.siteSettingRepository.persist(setting);
            return saved.call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY));
        }).invoke(_ -> Log.infof("country of the website saved: %s", country.code())).map(this::toCountry);
    }

    /** The texts of the laws as every formatted text: only what RichTextSanitizer lets through — no script, also from a file. */
    private static CountryDto sanitized(final CountryDto country) {
        final List<CountryDto.Jurisdiction> laws = country.jurisdictions().stream().map(law -> new CountryDto.Jurisdiction(law.key(), law.name(),
                law.required(), sanitized(law.law()), law.enforcementHeading(), sanitized(law.enforcement()), sanitized(law.schoolExemption()))).toList();
        return new CountryDto(country.code(), country.name(), country.phone(), country.addressOrder(), country.signLanguage(), country.legalPages(), laws);
    }

    private static Map<String, String> sanitized(final Map<String, String> texts) {
        final Map<String, String> clean = new LinkedHashMap<>();
        texts.forEach((language, text) -> clean.put(language, RichTextSanitizer.sanitize(text)));
        return clean;
    }

    /** The addresses of the pages the law of the country asks for, in every language ("impressum", "legal-notice" …). */
    public static Set<String> legalSlugs(final CountryDto country) {
        final Set<String> slugs = new LinkedHashSet<>();
        country.legalPages().forEach(page -> slugs.addAll(page.slug().values()));
        return slugs;
    }
}
