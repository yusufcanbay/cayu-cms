package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;
import de.cayu.cms.core.template.control.PageTemplateService;

/**
 * Applies a whole website to start from — only to an empty one (no pages yet), so nothing gets overwritten. What was
 * typed before (name, address, phone, mail) goes into the {@code [[…]]} at once; the rest stays to be filled in. Nothing
 * goes online yet — one step puts it online, reminding of the legal notice and the privacy policy (see {@link SiteLaunch}). In one transaction: all or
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

    @Inject
    AddressService addressService;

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
        final Uni<Void> media = this.inOrder(template.path(TemplateJson.MEDIA), photo -> this.createdPhoto(key, photo, language, ids));
        final Uni<Void> forms = this.inOrder(template.path(TemplateJson.FORMS), form -> this.createdForm(form, basics, from, language, ids));
        final Map<String, String> typed = this.basics(basics);
        // the main address from the basics, then the template's own — before the pages, which name them
        final ArrayNode addresses = this.templateContent.addresses(template, typed, () -> UUID.randomUUID().toString(), ids);
        final List<String> toFillIn = new ArrayList<>();
        final Map<String, UUID> pages = new LinkedHashMap<>();
        // nothing goes online yet; until it is, the pages list reminds of the legal notice and the privacy policy (SiteLaunch)
        final List<UUID> legal = new ArrayList<>();
        final Created made = new Created(pages, legal, toFillIn);
        final Uni<Void> created = this.inOrder(template.path(TemplateJson.PAGES), page -> this.page(page, ids, from, language, typed)
                .invoke(saved -> made.add(page, saved, language)));
        // the name, and the easy language switched on before the forms and pages that are written in it
        final SiteSettingsDto settings = new SiteSettingsDto(basics.name().strip(), language, site.languages(),
                this.easyLanguages(template, site, language), null, null);
        return this.siteSettingsService.saveSite(settings)
                .chain(() -> this.addressService.replaceAll(addresses))
                .chain(() -> media)
                .chain(() -> forms)
                .chain(() -> created)
                .chain(() -> this.formPageLinks(template, ids, pages, language))
                .chain(() -> this.menu(Menu.MAIN, template, pages, language))
                .chain(() -> this.menu(Menu.FOOTER, template, pages, language))
                .chain(() -> this.siteSettingsService.saveHomePage(new HomePageDto(pages.get(template.path(TemplateJson.HOME).asText()))))
                .chain(() -> this.siteSettingsService.saveDesign(this.templateContent.design(template.path(TemplateJson.DESIGN))))
                .chain(() -> this.siteLaunch.waitFor(legal))
                // an own template: saving the website later can bring it up to date
                .chain(() -> this.currentTemplate.remember(this.siteTemplates.isOwn(key) ? key : null))
                .map(ignored -> new Applied(pages.size(), toFillIn));
    }

    /**
     * A page of the template — its own blocks, or one of the page templates (legal notice, privacy …), both with the
     * typed basics in their {@code [[…]]}.
     */
    private Uni<PageDto> page(final JsonNode page, final Map<String, String> ids, final String from, final String language,
                              final Map<String, String> typed) {
        final Map<String, TranslationDto> translations = this.translations(page, language);
        final PageType kind = TemplateContent.pageType(page);
        if (page.hasNonNull(TemplateJson.TEMPLATE)) {
            final Uni<JsonNode> content = this.pageTemplateService.contentFor(page.path(TemplateJson.TEMPLATE).asText(), translations.keySet());
            return content.flatMap(found -> this.fromPageTemplate(kind, translations, found, typed));
        }
        final JsonNode resolved = this.templateContent.resolved(page.path(BlockJson.BLOCKS).deepCopy(), ids);
        final ArrayNode blocks = (ArrayNode) this.templateContent.inLanguage(resolved, from, language);
        blocks.forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        final ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.set(BlockJson.BLOCKS, blocks);
        return this.pageService.create(new PageCreateDto(kind, translations, content, null));
    }

    private Uni<PageDto> fromPageTemplate(final PageType kind, final Map<String, TranslationDto> translations,
                                          final JsonNode found, final Map<String, String> typed) {
        final JsonNode content = this.templateContent.filledIn(found, typed);
        content.path(BlockJson.BLOCKS).forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        return this.pageService.create(new PageCreateDto(kind, translations, content, null));
    }

    /** The page in the main language — and in its easy language, if the template has the page there ({@code "easyTitle"}). */
    private Map<String, TranslationDto> translations(final JsonNode page, final String language) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>();
        translations.put(language, new TranslationDto(page.path(TemplateJson.SLUG).asText(), page.path(TemplateJson.TITLE).asText(),
                page.path(TemplateJson.DESCRIPTION).asText(null)));
        if (page.hasNonNull(TemplateJson.EASY_TITLE) && Languages.EASY_SUPPORTED.contains(language)) {
            translations.put(Languages.easy(language), new TranslationDto(null, page.path(TemplateJson.EASY_TITLE).asText(), null));
        }
        return translations;
    }

    /** The easy languages of the website — with its main language, if the template comes with easy language. */
    private List<String> easyLanguages(final JsonNode template, final SiteSettingsDto site, final String language) {
        final List<String> easy = new ArrayList<>(site.easyLanguages() == null ? List.of() : site.easyLanguages());
        final boolean wanted = template.path(TemplateJson.EASY_LANGUAGE).asBoolean(false) && Languages.EASY_SUPPORTED.contains(language);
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
        return this.inOrder(template.path(TemplateJson.FORMS), form -> this.withPageLinks(form, ids, pages, language));
    }

    private Uni<?> withPageLinks(final JsonNode form, final Map<String, String> ids, final Map<String, UUID> pages,
                                 final String language) {
        final UUID privacy = pages.get(form.path(TemplateJson.CONSENT_PAGE).asText());
        boolean linksPage = false;
        for (final JsonNode link : form.path(TemplateJson.LINKS)) {
            linksPage = linksPage || pages.containsKey(link.path(TemplateJson.PAGE).asText());
        }
        if (privacy == null && !linksPage) {
            return Uni.createFrom().voidItem();
        }
        final UUID formId = UUID.fromString(ids.get(TemplateJson.FORM_REF + form.path(TemplateJson.KEY).asText()));
        return this.formService.findById(formId).flatMap(saved -> {
            final ObjectNode definition = this.linked(saved.definition(), form, privacy, pages, language);
            return this.formService.update(formId, new FormSaveDto(saved.name(), saved.recipientEmail(), definition));
        });
    }

    private ObjectNode linked(final JsonNode saved, final JsonNode form, final UUID privacy, final Map<String, UUID> pages,
                              final String language) {
        final ObjectNode definition = saved.deepCopy();
        if (privacy != null) {
            definition.put(FormJson.CONSENT_PAGE_ID, privacy.toString());
        }
        for (final JsonNode link : form.path(TemplateJson.LINKS)) {
            final UUID page = pages.get(link.path(TemplateJson.PAGE).asText());
            final ObjectNode field = FormDefinition.field(definition, link.path(TemplateJson.FIELD).asText());
            if (page == null || field == null) {
                continue;
            }
            field.put(FormJson.LINK_PAGE_ID, page.toString());
            final String label = link.path(TemplateJson.LABEL).asText("");
            if (!label.isBlank()) {
                field.putObject(FormJson.LINK_LABEL).put(language, label);
            }
        }
        return definition;
    }

    private Uni<Void> menu(final Menu menu, final JsonNode template, final Map<String, UUID> pages, final String language) {
        final List<MenuItemDto> items = new ArrayList<>();
        for (final JsonNode entry : template.path(TemplateJson.MENUS).path(menu.name())) {
            final UUID pageId = pages.get(entry.path(TemplateJson.PAGE).asText());
            final String url = entry.path(TemplateJson.URL).asText(null);
            // a page of the template, or an address (the link of an own template to somewhere else)
            if (pageId != null || url != null) {
                items.add(new MenuItemDto(Map.of(language, entry.path(TemplateJson.LABEL).asText()), pageId, pageId != null ? null : url,
                        entry.path(TemplateJson.LEVEL).asInt(0), entry.path(TemplateJson.ICON).asText(null), entry.path(TemplateJson.BUTTON).asBoolean(false)));
            }
        }
        return this.menuService.replace(menu, items).replaceWithVoid();
    }

    /** The typed basics, by the name of their placeholder. */
    private Map<String, String> basics(final SiteBasicsDto basics) {
        final Map<String, String> byName = new LinkedHashMap<>();
        for (final ContactField field : ContactField.values()) {
            byName.put(field.placeholder(), basics.value(field));
        }
        return byName;
    }

    /** One after another (the order of pages and menu entries matters, and they share the transaction). */
    /** A photo of the template in the media library; its key in the template now stands for its id. */
    private Uni<MediaDto> createdPhoto(final String key, final JsonNode photo, final String language, final Map<String, String> ids) {
        final String file = photo.path(TemplateJson.FILE).asText();
        final byte[] bytes = this.siteTemplates.bytes(key, file);
        final Map<String, String> alt = Map.of(language, photo.path(TemplateJson.ALT).asText());
        return this.mediaService.create(bytes, file, alt)
                .invoke(created -> ids.put(TemplateJson.MEDIA_REF + photo.path(TemplateJson.KEY).asText(), created.id().toString()));
    }

    /** A form of the template, sent to the mail address typed in, in the language of the website. */
    private Uni<FormDto> createdForm(final JsonNode form, final SiteBasicsDto basics, final String from, final String language,
                                     final Map<String, String> ids) {
        final JsonNode definition = this.templateContent.inLanguage(form.path(TemplateJson.DEFINITION).deepCopy(), from, language);
        final FormSaveDto saved = new FormSaveDto(form.path(TemplateJson.NAME).asText(), basics.email().strip(), definition);
        return this.formService.create(saved)
                .invoke(created -> ids.put(TemplateJson.FORM_REF + form.path(TemplateJson.KEY).asText(), created.id().toString()));
    }

    /** What applying the template made of its pages: their ids by key, the legal ones, and the titles of those still to fill in. */
    private record Created(Map<String, UUID> pages, List<UUID> legal, List<String> toFillIn) {

        void add(final JsonNode page, final PageDto saved, final String language) {
            this.pages.put(page.path(TemplateJson.KEY).asText(), saved.id());
            if (page.path(TemplateJson.LEGAL).asBoolean(false)) {
                this.legal.add(saved.id());
            }
            if (!saved.complete(language)) {
                this.toFillIn.add(page.path(TemplateJson.TITLE).asText());
            }
        }
    }

    private Uni<Void> inOrder(final JsonNode items, final Function<JsonNode, Uni<?>> step) {
        final List<JsonNode> list = new ArrayList<>();
        items.forEach(list::add);
        return Multi.createFrom().iterable(list).onItem().transformToUniAndConcatenate(step).collect().last().replaceWithVoid();
    }
}
