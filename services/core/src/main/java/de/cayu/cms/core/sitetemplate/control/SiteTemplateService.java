package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.boundary.ViewStateDto;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;
import de.cayu.cms.core.template.control.PageTemplateService;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Applies a whole website to start from — only to an empty one (no pages yet), so nothing gets overwritten. What was
 * typed before (name, address, phone, mail) goes into the {@code [[…]]} at once; the rest stays to be filled in. Nothing
 * goes online yet — first the legal notice and the privacy policy (see {@link SiteLaunch}). In one transaction: all or
 * nothing.
 */
@ApplicationScoped
public class SiteTemplateService {

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    TemplateContent templateContent;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageService pageService;

    @Inject
    PageTemplateService pageTemplateService;

    @Inject
    MediaService mediaService;

    @Inject
    FormService formService;

    @Inject
    MenuService menuService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteLaunch siteLaunch;

    @Inject
    CurrentTemplate currentTemplate;

    /** What came of it: the pages, and those that stay offline until their {@code [[…]]} are filled in. */
    public record Applied(int pages, List<String> toFillIn) {
    }

    /** A website can start from a template while it has no page yet. */
    @WithSession
    public Uni<Boolean> available() {
        return this.pageRepository.count().map(count -> count == 0);
    }

    @WithTransaction
    public Uni<Applied> apply(final String key, final SiteBasicsDto basics) {
        final JsonNode template = this.siteTemplates.find(key).orElseThrow(NotFoundException::new);
        return this.pageRepository.count()
                .invoke(count -> {
                    if (count > 0) {
                        throw ApiErrors.conflict("siteTemplate.notEmpty");
                    }
                })
                .flatMap(ignored -> this.siteSettingsService.getSite())
                .flatMap(site -> this.build(key, this.templateContent.filledIn(template, this.basics(basics)), basics, site))
                .invoke(applied -> Log.infof("site template %s applied: %d pages, %d to fill in", key, applied.pages(), applied.toFillIn().size()));
    }

    private Uni<Applied> build(final String key, final JsonNode template, final SiteBasicsDto basics, final SiteSettingsDto site) {
        final String language = site.defaultLanguage();
        final String from = this.templateContent.language(template);
        final Map<String, String> ids = new HashMap<>();
        final Uni<Void> media = this.inOrder(template.path("media"), photo -> this.mediaService
                .create(this.siteTemplates.bytes(key, photo.path("file").asText()), photo.path("file").asText(),
                        Map.of(language, photo.path("alt").asText()))
                .invoke(created -> ids.put("$media:" + photo.path("key").asText(), created.id().toString())));
        final Uni<Void> forms = this.inOrder(template.path("forms"), form -> this.formService
                .create(new FormSaveDto(form.path("name").asText(), basics.email().strip(),
                        this.templateContent.inLanguage(form.path("definition").deepCopy(), from, language)))
                .invoke(created -> ids.put("$form:" + form.path("key").asText(), created.id().toString())));
        final Map<String, String> typed = this.basics(basics);
        final List<String> toFillIn = new ArrayList<>();
        final Map<String, UUID> pages = new LinkedHashMap<>();
        // nothing goes online yet: first the legal notice and the privacy policy (SiteLaunch)
        final List<UUID> legal = new ArrayList<>();
        final Uni<Void> created = this.inOrder(template.path("pages"), page -> this.page(page, ids, from, language, typed)
                .invoke(saved -> {
                    pages.put(page.path("key").asText(), saved.id());
                    if (page.path("legal").asBoolean(false)) {
                        legal.add(saved.id());
                    }
                    if (!this.complete(saved, language)) {
                        toFillIn.add(page.path("title").asText());
                    }
                }));
        // the name, and the easy language switched on before the forms and pages that are written in it
        final SiteSettingsDto settings = new SiteSettingsDto(basics.name().strip(), language, site.languages(),
                this.easyLanguages(template, site, language), null);
        return this.siteSettingsService.saveSite(settings)
                .chain(() -> media)
                .chain(() -> forms)
                .chain(() -> created)
                .chain(() -> this.formPageLinks(template, ids, pages, language))
                .chain(() -> this.menu(Menu.MAIN, template, pages, language))
                .chain(() -> this.menu(Menu.FOOTER, template, pages, language))
                .chain(() -> this.siteSettingsService.saveHomePage(new HomePageDto(pages.get(template.path("home").asText()))))
                .chain(() -> this.siteSettingsService.saveDesign(this.templateContent.design(template.path("design"))))
                .chain(() -> this.siteLaunch.waitFor(legal))
                // an own template: saving the website later can bring it up to date
                .chain(() -> this.currentTemplate.remember(this.siteTemplates.isOwn(key) ? key : null))
                .map(ignored -> new Applied(pages.size(), toFillIn));
    }

    private boolean complete(final PageDto saved, final String language) {
        final ViewStateDto view = saved.views() == null ? null : saved.views().get(language);
        return view != null && view.missing().isEmpty();
    }

    /**
     * A page of the template — its own blocks, or one of the page templates (legal notice, privacy …), both with the
     * typed basics in their {@code [[…]]}.
     */
    private Uni<PageDto> page(final JsonNode page, final Map<String, String> ids, final String from, final String language,
                              final Map<String, String> typed) {
        final Map<String, TranslationDto> translations = this.translations(page, language);
        final PageType kind = PageType.valueOf(page.path("type").asText("PAGE"));
        if (page.hasNonNull("template")) {
            final Uni<JsonNode> content = this.pageTemplateService.contentFor(page.path("template").asText(), translations.keySet());
            return content.flatMap(found -> this.fromPageTemplate(kind, translations, found, typed));
        }
        final JsonNode resolved = this.templateContent.resolved(page.path("blocks").deepCopy(), ids);
        final ArrayNode blocks = (ArrayNode) this.templateContent.inLanguage(resolved, from, language);
        blocks.forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        final ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.set("blocks", blocks);
        return this.pageService.create(new PageCreateDto(kind, translations, content, null));
    }

    private Uni<PageDto> fromPageTemplate(final PageType kind, final Map<String, TranslationDto> translations,
                                          final JsonNode found, final Map<String, String> typed) {
        final JsonNode content = this.templateContent.filledIn(found, typed);
        content.path("blocks").forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        return this.pageService.create(new PageCreateDto(kind, translations, content, null));
    }

    /** The page in the main language — and in its easy language, if the template has the page there ({@code "easyTitle"}). */
    private Map<String, TranslationDto> translations(final JsonNode page, final String language) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>();
        translations.put(language, new TranslationDto(page.path("slug").asText(), page.path("title").asText(),
                page.path("description").asText(null)));
        if (page.hasNonNull("easyTitle") && Languages.EASY_SUPPORTED.contains(language)) {
            translations.put(Languages.easy(language), new TranslationDto(null, page.path("easyTitle").asText(), null));
        }
        return translations;
    }

    /** The easy languages of the website — with its main language, if the template comes with easy language. */
    private List<String> easyLanguages(final JsonNode template, final SiteSettingsDto site, final String language) {
        final List<String> easy = new ArrayList<>(site.easyLanguages() == null ? List.of() : site.easyLanguages());
        final boolean wanted = template.path("easyLanguage").asBoolean(false) && Languages.EASY_SUPPORTED.contains(language);
        if (wanted && !easy.contains(language)) {
            easy.add(language);
        }
        return easy;
    }

    /**
     * The pages the forms link — the privacy page of the consent, the pages of checkboxes ("the terms"): the forms are
     * made before the pages, so these are set once the pages are there.
     */
    private Uni<Void> formPageLinks(final JsonNode template, final Map<String, String> ids, final Map<String, UUID> pages,
                                    final String language) {
        return this.inOrder(template.path("forms"), form -> this.withPageLinks(form, ids, pages, language));
    }

    private Uni<?> withPageLinks(final JsonNode form, final Map<String, String> ids, final Map<String, UUID> pages,
                                 final String language) {
        final UUID privacy = pages.get(form.path("consentPage").asText());
        boolean linksPage = false;
        for (final JsonNode link : form.path("links")) {
            linksPage = linksPage || pages.containsKey(link.path("page").asText());
        }
        if (privacy == null && !linksPage) {
            return Uni.createFrom().voidItem();
        }
        final UUID formId = UUID.fromString(ids.get("$form:" + form.path("key").asText()));
        return this.formService.findById(formId).flatMap(saved -> {
            final ObjectNode definition = this.linked(saved.definition(), form, privacy, pages, language);
            return this.formService.update(formId, new FormSaveDto(saved.name(), saved.recipientEmail(), definition));
        });
    }

    private ObjectNode linked(final JsonNode saved, final JsonNode form, final UUID privacy, final Map<String, UUID> pages,
                              final String language) {
        final ObjectNode definition = saved.deepCopy();
        if (privacy != null) {
            definition.put("consentPageId", privacy.toString());
        }
        for (final JsonNode link : form.path("links")) {
            final UUID page = pages.get(link.path("page").asText());
            final ObjectNode field = TemplateContent.formField(definition, link.path("field").asText());
            if (page == null || field == null) {
                continue;
            }
            field.put("linkPageId", page.toString());
            final String label = link.path("label").asText("");
            if (!label.isBlank()) {
                field.putObject("linkLabel").put(language, label);
            }
        }
        return definition;
    }

    private Uni<Void> menu(final Menu menu, final JsonNode template, final Map<String, UUID> pages, final String language) {
        final List<MenuItemDto> items = new ArrayList<>();
        for (final JsonNode entry : template.path("menus").path(menu.name())) {
            final UUID pageId = pages.get(entry.path("page").asText());
            final String url = entry.path("url").asText(null);
            // a page of the template, or an address (the link of an own template to somewhere else)
            if (pageId != null || url != null) {
                items.add(new MenuItemDto(Map.of(language, entry.path("label").asText()), pageId, pageId != null ? null : url,
                        entry.path("sub").asBoolean(false), entry.path("icon").asText(null), entry.path("button").asBoolean(false)));
            }
        }
        return this.menuService.replace(menu, items).replaceWithVoid();
    }

    /** The typed basics, by the name of their placeholder. */
    private Map<String, String> basics(final SiteBasicsDto basics) {
        final List<String> values = Arrays.asList(basics.name(), basics.street(), basics.postalCode(), basics.city(),
                basics.phone(), basics.email());
        final Map<String, String> byName = new LinkedHashMap<>();
        for (int index = 0; index < TemplateContent.BASICS.size(); index++) {
            byName.put(TemplateContent.BASICS.get(index), values.get(index));
        }
        return byName;
    }

    /** One after another (the order of pages and menu entries matters, and they share the transaction). */
    private Uni<Void> inOrder(final JsonNode items, final Function<JsonNode, Uni<?>> step) {
        final List<JsonNode> list = new ArrayList<>();
        items.forEach(list::add);
        return Multi.createFrom().iterable(list).onItem().transformToUniAndConcatenate(step).collect().last().replaceWithVoid();
    }
}
