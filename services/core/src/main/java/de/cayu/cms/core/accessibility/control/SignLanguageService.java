package de.cayu.cms.core.accessibility.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.publish.control.SiteGenerator;
import de.cayu.cms.core.publish.control.SiteTexts;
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
    private static final int SLUG_LENGTH = 60;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    PageService pageService;

    @Inject
    SiteGenerator siteGenerator;

    @Inject
    ObjectMapper objectMapper;

    /** The page, if it was made and still exists. */
    public Uni<UUID> pageId() {
        final Uni<SiteSetting> setting = this.siteSettingsService.find(SiteSettingsService.SIGN_LANGUAGE);
        return setting.flatMap(found -> {
            if (found == null) {
                return Uni.createFrom().nullItem();
            }
            final UUID id = TextRules.uuidOrNull(found.getValue().path(SiteJson.PAGE_ID).asString(null));
            if (id == null) {
                return Uni.createFrom().nullItem();
            }
            final Uni<PageDto> page = this.pageService.findById(id).onFailure(NotFoundException.class).recoverWithNull();
            return page.map(existing -> existing == null ? null : existing.id());
        });
    }

    /** Makes the page (a draft from the template) — or gives the one made before. */
    public Uni<UUID> make() {
        return this.pageId().flatMap(existing -> {
            if (existing != null) {
                return Uni.createFrom().item(existing);
            }
            return this.create();
        });
    }

    /**
     * Chooses which page is the one in sign language — or none ({@code null}): the page itself stays as it is. The website is made anew, so the header links the chosen one.
     */
    public Uni<UUID> choose(final UUID pageId) {
        final Uni<Void> chosen = pageId == null ? this.forgetChoice() : this.pageService.findById(pageId).replaceWithVoid().call(() -> this.remember(pageId));
        return chosen.invoke(() -> Log.infof("sign language page set to %s", pageId)).call(this.siteGenerator::generate).flatMap(_ -> this.pageId());
    }

    /**
     * Named neutrally, as in the texts of the website ("Gebärdensprache", {@code gebaerdensprache}) — which sign language
     * it is the people of the website say on the page.
     */
    private Uni<UUID> create() {
        final String title = SiteTexts.messages(Languages.GERMAN).signLanguage();
        final Uni<String> slug = this.pageService.freeSlug(TextRules.slug(title, SLUG_LENGTH));
        return slug.flatMap(free -> {
            final PageCreateDto page = new PageCreateDto(PageType.PAGE, Map.of(Languages.GERMAN, new TranslationDto(free, title, null)), null, TEMPLATE, null);
            return this.pageService.create(page);
        }).map(PageDto::id).call(this::remember).invoke(id -> Log.infof("sign language page %s made", id));
    }

    /** No page in sign language any more (the page itself stays). */
    @WithTransaction
    Uni<Void> forgetChoice() {
        return this.siteSettingRepository.deleteById(SiteSettingsService.SIGN_LANGUAGE).replaceWithVoid();
    }

    @WithTransaction
    Uni<Void> remember(final UUID pageId) {
        final ObjectNode value = this.objectMapper.createObjectNode().put(SiteJson.PAGE_ID, pageId.toString());
        return this.siteSettingRepository.upsert(SiteSettingsService.SIGN_LANGUAGE, value).replaceWithVoid();
    }
}
