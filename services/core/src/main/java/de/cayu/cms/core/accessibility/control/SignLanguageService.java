package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The page in German Sign Language (§ 4 BITV 2.0: on the home page, what the website is about, how to find one's way, the essentials of the accessibility statement). Made from the
 * page template "signlanguage" — it stays offline until its video is there; once online, every page links it in the header, the statement at its top.
 */
@ApplicationScoped
public class SignLanguageService {

    private static final String TEMPLATE = "signlanguage";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    PageService pageService;

    @Inject
    PageRepository pageRepository;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    CountryService countryService;

    /** The page, if it was made and still exists. */
    public Uni<UUID> pageId() {
        final Uni<SiteSetting> setting = this.siteSettingsService.find(SiteSettingsService.SIGN_LANGUAGE);
        return setting.flatMap(found -> {
            if (found == null) {
                return Uni.createFrom().nullItem();
            }
            final UUID id = TextRules.uuidOrNull(found.getValue().path(SiteJson.PAGE_ID).asText(null));
            if (id == null) {
                return Uni.createFrom().nullItem();
            }
            final Uni<PageDto> page = this.pageService.findById(id).onFailure().recoverWithNull();
            return page.map(existing -> existing == null ? null : existing.id());
        });
    }

    /** Makes the page (a draft from the template) — or gives the one made before. */
    public Uni<UUID> make() {
        return this.pageId().flatMap(existing -> {
            if (existing != null) {
                return Uni.createFrom().item(existing);
            }
            final Uni<CountryDto.SignLanguage> sign = this.countryService.current().map(CountryDto::signLanguage);
            return sign.flatMap(this::create);
        });
    }

    /**
     * Chooses which page is the one in sign language — or none ({@code null}): the page itself stays as it is. The website is made anew, so the header links the chosen one.
     */
    public Uni<UUID> choose(final UUID pageId) {
        final Uni<Void> chosen = pageId == null ? this.forgetChoice() : this.pageService.findById(pageId).replaceWithVoid().call(() -> this.remember(pageId));
        return chosen.invoke(() -> Log.infof("sign language page set to %s", pageId)).call(this.siteGenerator::generate).flatMap(_ -> this.pageId());
    }

    /** Named after the sign language of the country ("Deutsche Gebärdensprache", {@code gebaerdensprache}). */
    private Uni<UUID> create(final CountryDto.SignLanguage sign) {
        final String title = textIn(sign.name(), Languages.GERMAN);
        final Uni<String> slug = this.freeSlug(textIn(sign.slug(), Languages.GERMAN), 1);
        return slug.flatMap(free -> {
            final PageCreateDto page = new PageCreateDto(PageType.PAGE, Map.of(Languages.GERMAN, new TranslationDto(free, title, null)), null, TEMPLATE);
            return this.pageService.create(page);
        }).map(PageDto::id).call(this::remember).invoke(id -> Log.infof("sign language page %s made", id));
    }

    /** The text in that language, else the first there is. */
    private static String textIn(final Map<String, String> texts, final String language) {
        final String text = texts.get(language);
        return text != null ? text : texts.values().iterator().next();
    }

    /** No page in sign language any more (the page itself stays). */
    @WithTransaction
    Uni<Void> forgetChoice() {
        return this.siteSettingRepository.deleteById(SiteSettingsService.SIGN_LANGUAGE).replaceWithVoid();
    }

    /** {@code gebaerdensprache} — or, if a page has that address already, {@code gebaerdensprache-2} and so on. */
    @WithSession
    Uni<String> freeSlug(final String wanted, final int number) {
        final String slug = number == 1 ? wanted : wanted + "-" + number;
        final Uni<Boolean> taken = this.pageRepository.isSlugTaken(PageType.PAGE, Languages.GERMAN, slug, null);
        return taken.flatMap(isTaken -> isTaken ? this.freeSlug(wanted, number + 1) : Uni.createFrom().item(slug));
    }

    @WithTransaction
    Uni<Void> remember(final UUID pageId) {
        return this.siteSettingRepository.findById(SiteSettingsService.SIGN_LANGUAGE).flatMap(setting -> {
            final ObjectNode value = this.objectMapper.createObjectNode().put(SiteJson.PAGE_ID, pageId.toString());
            if (setting != null) {
                setting.setValue(value);
                return Uni.createFrom().voidItem();
            }
            final SiteSetting kept = new SiteSetting();
            kept.setKey(SiteSettingsService.SIGN_LANGUAGE);
            kept.setValue(value);
            return this.siteSettingRepository.persist(kept).replaceWithVoid();
        });
    }
}
