package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.footer.control.FooterService;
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
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;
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
    FooterService footerService;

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

    @Inject
    SocialService socialService;

    @Inject
    TemplateCalendar templateCalendar;

    @Inject
    TemplatePinboard templatePinboard;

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
        // the further languages of the template, where the website has its main language; else only that one, as before
        final Set<String> others = language.equals(from) ? this.templateContent.otherLanguages(template) : Set.of();
        final Texts texts = new Texts(from, language, others);
        final Map<String, String> ids = new HashMap<>();
        final Uni<Void> media = this.inOrder(template.path(TemplateJson.MEDIA), photo -> this.createdMedium(key, photo, texts, ids));
        final Uni<Void> forms = this.inOrder(template.path(TemplateJson.FORMS), form -> this.createdForm(form, basics, from, language, ids));
        final Map<String, String> typed = this.basics(basics);
        // the main address from the basics, then the template's own — before the pages, which name them
        final ArrayNode addresses = this.templateContent.addresses(template, typed, () -> UUID.randomUUID().toString(), ids);
        final List<String> toFillIn = new ArrayList<>();
        final Map<String, UUID> pages = new LinkedHashMap<>();
        // nothing goes online yet; until it is, the pages list reminds of the legal notice and the privacy policy (SiteLaunch)
        final List<UUID> legal = new ArrayList<>();
        final Created made = new Created(pages, legal, toFillIn);
        final Uni<Void> created = this.inOrder(template.path(TemplateJson.PAGES), page -> this.page(page, ids, texts, typed)
                .invoke(saved -> made.add(page, saved, language))
                // the pages after it may link it
                .invoke(saved -> ids.put(TemplateJson.PAGE_REF + page.path(TemplateJson.KEY).asString(), Urls.PAGE_PREFIX + saved.id())));
        // the name, the further languages and the easy language switched on before the forms and pages that are written in them
        final SiteSettingsDto settings = new SiteSettingsDto(basics.name().strip(), language, this.languages(site, language, others),
                this.easyLanguages(template, site, language), null, null);
        return this.siteSettingsService.saveSite(settings)
                .chain(() -> this.addressService.replaceAll(addresses))
                // an own template brings the links of the website it was made from; one of the collection has none
                .chain(() -> this.socialService.replace(SocialLinks.read(template.path(TemplateJson.SOCIAL))))
                .chain(() -> media)
                .chain(() -> forms)
                // the categories before the pages, whose blocks name them
                .chain(() -> this.templateCalendar.created(template, from, language, others, ids))
                .chain(() -> this.templatePinboard.created(template, from, language, others, ids))
                .chain(() -> created)
                .chain(() -> this.formPageLinks(template, ids, pages, language))
                .chain(() -> this.menu(Menu.MAIN, template, pages, texts))
                .chain(() -> this.menu(Menu.FOOTER, template, pages, texts))
                .chain(() -> this.footer(template, ids, texts, pages))
                .chain(() -> this.siteSettingsService.saveHomePage(new HomePageDto(pages.get(template.path(TemplateJson.HOME).asString()))))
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
    private Uni<PageDto> page(final JsonNode page, final Map<String, String> ids, final Texts texts, final Map<String, String> typed) {
        final String language = texts.language();
        final Map<String, TranslationDto> translations = this.translations(page, texts);
        final PageType kind = TemplateContent.pageType(page);
        if (page.hasNonNull(TemplateJson.TEMPLATE)) {
            final Uni<JsonNode> content = this.pageTemplateService.contentFor(page.path(TemplateJson.TEMPLATE).asString(), translations.keySet());
            return content.flatMap(found -> this.fromPageTemplate(kind, translations, found, typed));
        }
        final JsonNode resolved = this.templateContent.resolved(page.path(BlockJson.BLOCKS).deepCopy(), ids);
        final ArrayNode blocks = (ArrayNode) this.templateContent.inLanguage(resolved, texts.from(), language, texts.others());
        blocks.forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        final ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.set(BlockJson.BLOCKS, blocks);
        return this.pageService.create(new PageCreateDto(kind, translations, content, null, null), this.postDate(page));
    }

    /** The day of a post ({@code "$date:-12"}: counted from today, so the posts of a template are always new); none: set on publishing. */
    private LocalDate postDate(final JsonNode page) {
        if (!page.hasNonNull(TemplateJson.POST_DATE)) {
            return null;
        }
        final JsonNode day = this.templateContent.resolved(page.get(TemplateJson.POST_DATE).deepCopy(), Map.of());
        try {
            return LocalDate.parse(day.asString());
        } catch (final DateTimeParseException _) {
            // no day: the post gets the day it goes online, like one written by hand
            return null;
        }
    }

    /** The languages of the website — with the further ones of the template. */
    private List<String> languages(final SiteSettingsDto site, final String language, final Set<String> others) {
        final Set<String> all = new LinkedHashSet<>(site.languages() == null ? List.of(language) : site.languages());
        all.add(language);
        all.addAll(others);
        return new ArrayList<>(all);
    }

    private Uni<PageDto> fromPageTemplate(final PageType kind, final Map<String, TranslationDto> translations,
                                          final JsonNode found, final Map<String, String> typed) {
        final JsonNode content = this.templateContent.filledIn(found, typed);
        content.path(BlockJson.BLOCKS).forEach(block -> this.templateContent.withoutTypedPlaceholders(block));
        return this.pageService.create(new PageCreateDto(kind, translations, content, null, null));
    }

    /**
     * The page in the main language — in its easy language, if the template has the page there ({@code "easyTitle"}), and in the further
     * languages of the template it has ({@code "views"}).
     */
    private Map<String, TranslationDto> translations(final JsonNode page, final Texts texts) {
        final String language = texts.language();
        final Map<String, TranslationDto> translations = new LinkedHashMap<>();
        translations.put(language, new TranslationDto(page.path(TemplateJson.SLUG).asString(), page.path(TemplateJson.TITLE).asString(),
                page.path(TemplateJson.DESCRIPTION).asString(null)));
        if (page.hasNonNull(TemplateJson.EASY_TITLE) && Languages.EASY_SUPPORTED.contains(language)) {
            translations.put(Languages.easy(language), new TranslationDto(null, page.path(TemplateJson.EASY_TITLE).asString(), null));
        }
        for (final String other : texts.others()) {
            final JsonNode view = page.path(TemplateJson.VIEWS).path(other);
            if (view.hasNonNull(TemplateJson.TITLE)) {
                translations.put(other, new TranslationDto(view.path(TemplateJson.SLUG).asString(null), view.path(TemplateJson.TITLE).asString(),
                        view.path(TemplateJson.DESCRIPTION).asString(null)));
            }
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
        final UUID privacy = pages.get(form.path(TemplateJson.CONSENT_PAGE).asString());
        boolean linksPage = false;
        for (final JsonNode link : form.path(TemplateJson.LINKS)) {
            linksPage = linksPage || pages.containsKey(link.path(TemplateJson.PAGE).asString());
        }
        if (privacy == null && !linksPage) {
            return Uni.createFrom().voidItem();
        }
        final UUID formId = UUID.fromString(ids.get(TemplateJson.FORM_REF + form.path(TemplateJson.KEY).asString()));
        return this.formService.findById(formId).flatMap(saved -> {
            final ObjectNode definition = this.linked(saved.definition(), form, privacy, pages, language);
            return this.formService.update(formId, new FormSaveDto(saved.name(), saved.recipientEmail(), definition, saved.version()));
        });
    }

    private ObjectNode linked(final JsonNode saved, final JsonNode form, final UUID privacy, final Map<String, UUID> pages,
                              final String language) {
        final ObjectNode definition = (ObjectNode) saved.deepCopy();
        if (privacy != null) {
            definition.put(FormJson.CONSENT_PAGE_ID, privacy.toString());
        }
        for (final JsonNode link : form.path(TemplateJson.LINKS)) {
            final UUID page = pages.get(link.path(TemplateJson.PAGE).asString());
            final ObjectNode field = FormDefinition.field(definition, link.path(TemplateJson.FIELD).asString());
            if (page == null || field == null) {
                continue;
            }
            field.put(FormJson.LINK_PAGE_ID, page.toString());
            final String label = link.path(TemplateJson.LABEL).asString("");
            if (!label.isBlank()) {
                field.putObject(FormJson.LINK_LABEL).put(language, label);
            }
        }
        return definition;
    }

    private Uni<Void> menu(final Menu menu, final JsonNode template, final Map<String, UUID> pages, final Texts texts) {
        final List<MenuItemDto> items = new ArrayList<>();
        for (final JsonNode entry : template.path(TemplateJson.MENUS).path(menu.name())) {
            final UUID pageId = pages.get(entry.path(TemplateJson.PAGE).asString());
            final String url = entry.path(TemplateJson.URL).asString(null);
            // a page of the template, or an address (the link of an own template to somewhere else)
            if (pageId != null || url != null) {
                items.add(new MenuItemDto(texts.of(entry.path(TemplateJson.LABEL)), pageId, pageId != null ? null : url,
                        entry.path(TemplateJson.LEVEL).asInt(0), entry.path(TemplateJson.ICON).asString(null), entry.path(TemplateJson.BUTTON).asBoolean(false)));
            }
        }
        return this.menuService.replace(menu, items).replaceWithVoid();
    }

    /**
     * The footer (ticket #45): an own template brings it whole; one without (the collection, older own templates, a WordPress website) gets the
     * footer made from its footer menu — no saved footer left over.
     */
    private Uni<Void> footer(final JsonNode template, final Map<String, String> ids, final Texts texts, final Map<String, UUID> pages) {
        if (!template.hasNonNull(TemplateJson.FOOTER)) {
            return this.footerService.forget();
        }
        final JsonNode resolved = this.templateContent.resolved(template.get(TemplateJson.FOOTER).deepCopy(), ids);
        final JsonNode inLanguage = this.templateContent.inLanguage(resolved, texts.from(), texts.language(), texts.others());
        final ObjectNode footer = TemplateFooter.applied(inLanguage, new HashSet<>(pages.values()));
        return this.footerService.fromTemplate(footer, new HashSet<>(pages.values()));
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
    /**
     * A photo, video or subtitles of the template in the media library; its key in the template now stands for its id. A video goes in as a
     * file, like an upload — it is not read into a picture.
     */
    private Uni<MediaDto> createdMedium(final String key, final JsonNode medium, final Texts texts, final Map<String, String> ids) {
        final String file = medium.path(TemplateJson.FILE).asString();
        final byte[] bytes = this.siteTemplates.bytes(key, file);
        final Map<String, String> alt = texts.of(medium.path(TemplateJson.ALT));
        final Uni<MediaDto> created;
        if (TemplatePhotos.isVideoOrCaptions(file)) {
            created = this.mediaFromFile(bytes, file, alt);
        } else {
            created = this.mediaService.create(bytes, file, alt);
        }
        return created.invoke(made -> ids.put(TemplateJson.MEDIA_REF + medium.path(TemplateJson.KEY).asString(), made.id().toString()));
    }

    /** A video or subtitles stored from a file of its own (removed afterwards), as an upload is. */
    private Uni<MediaDto> mediaFromFile(final byte[] bytes, final String file, final Map<String, String> alt) {
        final Path written;
        try {
            written = Files.createTempFile("cayu-template-", "-" + file);
            Files.write(written, bytes);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return this.mediaService.imported(UUID.randomUUID(), written, file, alt)
                .eventually(() -> deleteQuietly(written));
    }

    private static void deleteQuietly(final Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (final IOException exception) {
            Log.warnf("temporary file %s of a template not removed: %s", file.getFileName(), exception.getMessage());
        }
    }

    /**
     * The languages a template is applied in: written in {@code from}, applied in {@code language}, with the further languages {@code others}
     * (only where the website's main language is the template's).
     */
    private record Texts(String from, String language, Set<String> others) {

        /** A text of the template (one, or one per language) in the languages of the website it has. */
        Map<String, String> of(final JsonNode value) {
            if (!this.language.equals(this.from)) {
                final String text = TemplateContent.text(value, this.from);
                return text.isEmpty() ? Map.of() : Map.of(this.language, text);
            }
            final List<String> languages = new ArrayList<>();
            languages.add(this.language);
            languages.addAll(this.others);
            return TemplateContent.texts(value, languages);
        }
    }

    /** A form of the template, sent to the mail address typed in, in the language of the website. */
    private Uni<FormDto> createdForm(final JsonNode form, final SiteBasicsDto basics, final String from, final String language,
                                     final Map<String, String> ids) {
        final JsonNode definition = this.templateContent.inLanguage(form.path(TemplateJson.DEFINITION).deepCopy(), from, language);
        final FormSaveDto saved = new FormSaveDto(form.path(TemplateJson.NAME).asString(), basics.email().strip(), definition, null);
        return this.formService.create(saved)
                .invoke(created -> ids.put(TemplateJson.FORM_REF + form.path(TemplateJson.KEY).asString(), created.id().toString()));
    }

    /** What applying the template made of its pages: their ids by key, the legal ones, and the titles of those still to fill in. */
    private record Created(Map<String, UUID> pages, List<UUID> legal, List<String> toFillIn) {

        void add(final JsonNode page, final PageDto saved, final String language) {
            this.pages.put(page.path(TemplateJson.KEY).asString(), saved.id());
            if (page.path(TemplateJson.LEGAL).asBoolean(false)) {
                this.legal.add(saved.id());
            }
            if (!saved.complete(language)) {
                this.toFillIn.add(page.path(TemplateJson.TITLE).asString());
            }
        }
    }

    private Uni<Void> inOrder(final JsonNode items, final Function<JsonNode, Uni<?>> step) {
        final List<JsonNode> list = new ArrayList<>();
        items.forEach(list::add);
        return Multi.createFrom().iterable(list).onItem().transformToUniAndConcatenate(step).collect().last().replaceWithVoid();
    }
}
