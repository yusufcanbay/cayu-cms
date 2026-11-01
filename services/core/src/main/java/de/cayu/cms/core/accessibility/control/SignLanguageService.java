package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Map;
import java.util.UUID;

/**
 * The page in German Sign Language (§ 4 BITV 2.0: on the home page, what the website is about, how to find one's way,
 * the essentials of the accessibility statement). Made from the page template "signlanguage" — it stays offline until
 * its video is there; once online, every page links it in the header, the statement at its top.
 */
@ApplicationScoped
public class SignLanguageService {

    private static final String TEMPLATE = "signlanguage";
    private static final String SLUG = "gebaerdensprache";
    private static final String TITLE = "Deutsche Gebärdensprache";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageService pageService;

    @Inject
    ObjectMapper objectMapper;

    /** The page, if it was made and still exists. */
    public Uni<UUID> pageId() {
        final Uni<SiteSetting> setting = Panache.withSession(() -> this.siteSettingRepository.findById(SiteSettingsService.SIGN_LANGUAGE));
        return setting.flatMap(found -> {
            final String id = found == null ? null : found.getValue().path("pageId").asText(null);
            if (id == null) {
                return Uni.createFrom().nullItem();
            }
            final Uni<PageDto> page = this.pageService.findById(UUID.fromString(id)).onFailure().recoverWithNull();
            return page.map(existing -> existing == null ? null : existing.id());
        });
    }

    /** Makes the page (a draft from the template) — or gives the one made before. */
    public Uni<UUID> make() {
        return this.pageId().flatMap(existing -> {
            if (existing != null) {
                return Uni.createFrom().item(existing);
            }
            final PageCreateDto page = new PageCreateDto(PageType.PAGE, Map.of("de", new TranslationDto(SLUG, TITLE, null)), null, TEMPLATE);
            return this.pageService.create(page).map(PageDto::id).call(this::remember)
                    .invoke(id -> Log.infof("sign language page %s made", id));
        });
    }

    private Uni<Void> remember(final UUID pageId) {
        return Panache.withTransaction(() -> this.siteSettingRepository.findById(SiteSettingsService.SIGN_LANGUAGE).flatMap(setting -> {
            final SiteSetting kept = setting != null ? setting : new SiteSetting();
            kept.setKey(SiteSettingsService.SIGN_LANGUAGE);
            kept.setValue(this.objectMapper.createObjectNode().put("pageId", pageId.toString()));
            return setting != null ? Uni.createFrom().voidItem() : this.siteSettingRepository.persist(kept).replaceWithVoid();
        }));
    }
}
