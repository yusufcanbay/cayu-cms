package de.cayu.cms.core.export.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.WebApplicationException;

import io.quarkus.logging.Log;

import de.cayu.cms.core.accessibility.boundary.LanguageWordsDto;
import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.boundary.WordListDto;
import de.cayu.cms.core.accessibility.control.AccessibilityWords;
import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.accessibility.control.WordKind;
import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageContentValidator;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.boundary.FormTargetDto;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.media.boundary.MediaUpdateDto;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.setting.boundary.CustomCssDto;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.CustomCss;
import de.cayu.cms.core.setting.control.CustomCssRules;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;
import de.cayu.cms.core.template.boundary.PageTemplateCreateDto;
import de.cayu.cms.core.template.entity.PageTemplate;

/**
 * The export read and checked as if everything in it were typed in ({@link ImportService} writes it): nothing is changed here, one thing wrong and the
 * whole file is refused.
 */
@ApplicationScoped
public class ImportPlan {

    /** The key of an own website template, as SiteTemplates gives it: a UUID or small letters, digits, "-". "praxis" ✓, "01a1b246-ad77-…" ✓, "../x" ✗. */
    private static final Pattern TEMPLATE_KEY = Pattern.compile("^[a-z0-9-]{1,40}$");
    private static final String LEGAL = "legal";
    private static final String KEY = "key";
    /** A footer of the export is not one CaYu would save (the import is refused as a whole, see {@link #bad()}). */
    private static final String INVALID_FOOTER = "footer.invalid";
    /** Longest name of a page template (characters), the same as when saving one in the admin. */
    static final int MAX_TEMPLATE_NAME = PageTemplateCreateDto.MAX_NAME;

    @Inject
    ExportCalendar exportCalendar;

    @Inject
    ExportPinboard exportPinboard;

    @Inject
    PageService pageService;

    @Inject
    PageContentValidator contentValidator;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    CustomCss customCssRules;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    /** An earlier version of a page, as the export has it. */
    record Revision(UUID id, Page page, RevisionReason reason, JsonNode translations, JsonNode content, Instant created, Instant modified) {
    }

    /**
     * The version of the export's blocks, and the addresses of the website they come to — those of the export, and those its older blocks still had
     * in them (ContentSteps moves them there).
     */
    record ContentVersion(int number, AddressBook addresses) {
    }

    /** Everything checked, ready to be written. */
    record Plan(SiteSettingsDto site, SiteLanguages languages, DesignDto design, List<Page> pages, List<Revision> revisions, List<Form> forms,
                List<FormTarget> targets, Map<Menu, List<MenuItemDto>> menus, List<PageTemplate> templates, Map<String, JsonNode> settings,
                List<LanguageWordsDto> words, Map<UUID, ImportArchive.Medium> media, Map<UUID, Map<String, String>> altTexts, int webhooks,
                ExportCalendar.Calendar calendar, List<PinboardNote> pinboard) {
    }

    /**
     * Whether search engines may take up the website: a file from elsewhere does not decide it (a demo exported with "no" would hide the real website
     * — null keeps the one saved here); the website online brought back keeps its own.
     */
    private SiteSettingsDto searchEnginesOf(final SiteSettingsDto site, final ImportService.Mode mode) {
        if (!mode.backup()) {
            return site;
        }
        return new SiteSettingsDto(site.name(), site.defaultLanguage(), site.languages(), site.easyLanguages(), site.footerText(), null);
    }

    Plan planned(final ImportArchive.Read read, final ImportService.Mode mode) {
        final ObjectNode content = read.content();
        final int version = content.path(ExportJson.CONTENT_VERSION).asInt(0);
        if (version > ContentSteps.VERSION) {
            throw ApiErrors.badRequest(ImportArchive.NEWER);
        }
        if (version < 1) {
            throw this.bad();
        }
        final JsonNode settings = content.path(ExportJson.SETTINGS);
        final ContentVersion contentVersion = new ContentVersion(version, this.addresses(settings.path(AddressService.KEY)));
        final SiteSettingsDto exported = this.valid(this.read(settings.path(SiteSettingsService.SITE), SiteSettingsDto.class));
        final SiteSettingsDto site = this.searchEnginesOf(exported, mode);
        final SiteLanguages languages = this.siteSettingsService.toLanguages(settings.path(SiteSettingsService.SITE));
        final Map<UUID, Page> pages = this.pages(content.path(ExportJson.PAGES), languages, contentVersion);
        final List<Revision> revisions = this.revisions(content.path(ExportJson.REVISIONS), pages, languages, contentVersion);
        final List<Form> forms = new ArrayList<>();
        final List<FormTarget> targets = new ArrayList<>();
        final boolean withoutConsent = content.path(ExportJson.VERSION).asInt() <= ExportService.WITHOUT_CONSENT_FIELD;
        final int webhooks = this.forms(content.path(ExportJson.FORMS), languages, forms, targets, withoutConsent);
        // the forms that never left (with their webhooks) stay as they are in the database
        forms.removeIf(form -> mode.keptForms().contains(form.getId()));
        targets.removeIf(target -> mode.keptForms().contains(target.getFormId()));
        final Map<Menu, List<MenuItemDto>> menus = this.menus(content.path(ExportJson.MENU_ITEMS), pages.keySet());
        final List<PageTemplate> checkedTemplates = this.templates(content.path(ExportJson.PAGE_TEMPLATES), languages, contentVersion);
        final List<PageTemplate> templates;
        if (mode.templates()) {
            templates = checkedTemplates;
        } else {
            templates = List.of();
        }
        final Map<UUID, Map<String, String>> altTexts = this.altTexts(content.path(ExportJson.MEDIA));
        final Set<UUID> formIds = new HashSet<>();
        forms.forEach(form -> formIds.add(form.getId()));
        formIds.addAll(mode.keptForms());
        final Map<String, JsonNode> kept = this.keptSettings(settings, pages.keySet(), formIds, languages, contentVersion,
                content.path(ExportJson.VERSION).asInt());
        final List<LanguageWordsDto> words = this.words(settings.path(AccessibilityWords.KEY), languages);
        final DesignDto design = this.design(settings);
        final ExportCalendar.Calendar calendar = this.calendar(content, languages, mode);
        final List<PinboardNote> pinboard = this.pinboard(content, languages, mode);
        return new Plan(site, languages, design, List.copyOf(pages.values()), revisions, forms, targets, menus, templates, kept, words, read.media(),
                altTexts, webhooks, calendar, pinboard);
    }

    /** The calendar of the export, checked — an older export has none (the website it came from had none); null: the calendar stays. */
    private ExportCalendar.Calendar calendar(final JsonNode content, final SiteLanguages languages, final ImportService.Mode mode) {
        if (!mode.calendar()) {
            return null;
        }
        if (content.path(ExportJson.VERSION).asInt() <= ExportService.WITHOUT_CALENDAR) {
            return ExportCalendar.Calendar.EMPTY;
        }
        try {
            return this.exportCalendar.read(content.path(ExportJson.CALENDAR), Set.copyOf(languages.views()));
        } catch (final ExportCalendar.BadCalendarException exception) {
            Log.debugf("import refused: %s", exception.getMessage());
            throw this.bad();
        }
    }

    /** The notes of the export, checked — an older export has none; null: the pinboard stays, like the calendar (Mode). */
    private List<PinboardNote> pinboard(final JsonNode content, final SiteLanguages languages, final ImportService.Mode mode) {
        if (!mode.calendar()) {
            return null;
        }
        if (content.path(ExportJson.VERSION).asInt() <= ExportService.WITHOUT_PINBOARD) {
            return List.of();
        }
        try {
            return this.exportPinboard.read(content.path(ExportJson.PINBOARD), Set.copyOf(languages.views()));
        } catch (final ExportPinboard.BadPinboardException exception) {
            Log.debugf("import refused: %s", exception.getMessage());
            throw this.bad();
        }
    }

    private Map<UUID, Page> pages(final JsonNode list, final SiteLanguages languages, final ContentVersion contentVersion) {
        final Map<UUID, Page> pages = new LinkedHashMap<>();
        // an address once per kind and language view, as the editor keeps it
        final Set<String> addresses = new HashSet<>();
        for (final JsonNode node : list) {
            final Page page = this.page(node, languages, contentVersion, addresses);
            if (pages.put(page.getId(), page) != null) {
                throw this.bad();
            }
        }
        return pages;
    }

    /** One page with its texts and content; its addresses join those taken by the pages before it. */
    private Page page(final JsonNode node, final SiteLanguages languages, final ContentVersion contentVersion, final Set<String> addresses) {
        final Page page = new Page();
        page.setId(this.id(node));
        page.setType(this.enumOf(PageType.class, node.path(ExportJson.TYPE).asString()));
        page.setStatus(this.enumOf(PageStatus.class, node.path(ExportJson.STATUS).asString()));
        final PageTexts texts = this.pageTexts(node.path(ExportJson.TRANSLATIONS));
        this.pageService.checkTranslationRules(page.getType(), texts.draft(), languages, texts.draft().keySet());
        takeAddresses(page.getType(), texts.draft(), addresses);
        this.readContent(page, node, contentVersion, this.viewsOf(languages, texts.draft().keySet()));
        page.setPublishedAt(this.instant(node.path(ExportJson.PUBLISHED_AT)));
        if (page.getType() == PageType.POST) {
            page.setPostDate(this.date(node.path(ExportJson.POST_DATE)));
        }
        texts.draft().forEach((view, draft) -> page.getTranslations().put(view, translation(draft, texts.published().get(view))));
        return page;
    }

    /** The texts of a page per language view: as in the draft, and as online (only the views that are). */
    private record PageTexts(Map<String, TranslationDto> draft, Map<String, TranslationDto> published) {
    }

    private PageTexts pageTexts(final JsonNode translations) {
        final PageTexts result = new PageTexts(new LinkedHashMap<>(), new LinkedHashMap<>());
        translations.properties().forEach(view -> {
            final JsonNode texts = view.getValue();
            result.draft().put(view.getKey(), this.valid(new TranslationDto(texts.path(ExportJson.SLUG).asString(null), texts.path(ExportJson.TITLE).asString(null),
                    texts.path(ExportJson.DESCRIPTION).asString(null))));
            if (texts.hasNonNull(ExportJson.PUBLISHED_TITLE)) {
                result.published().put(view.getKey(), this.valid(new TranslationDto(null, texts.path(ExportJson.PUBLISHED_TITLE).asString(),
                        texts.path(ExportJson.PUBLISHED_DESCRIPTION).asString(null))));
            }
        });
        // the view of each translation like a saved one: a language key ("de", "en-GB", "de-x-easy"), nothing else
        if (result.draft().isEmpty() || !result.draft().keySet().stream().allMatch(key -> key.matches(Languages.KEY_PATTERN))) {
            throw this.bad();
        }
        return result;
    }

    private static void takeAddresses(final PageType type, final Map<String, TranslationDto> translations, final Set<String> addresses) {
        translations.forEach((view, texts) -> {
            if (texts.slug() != null && !addresses.add(type + " " + view + " " + texts.slug())) {
                throw ApiErrors.conflict("page.slugTaken");
            }
        });
    }

    private void readContent(final Page page, final JsonNode node, final ContentVersion contentVersion, final Set<String> views) {
        page.setContent(this.blocks("page", page.getId(), node.path(ExportJson.CONTENT), contentVersion, views));
        if (node.hasNonNull(ExportJson.PUBLISHED_CONTENT)) {
            page.setPublishedContent(this.blocks("published page", page.getId(), node.path(ExportJson.PUBLISHED_CONTENT), contentVersion, views));
        } else if (page.getStatus() == PageStatus.PUBLISHED) {
            // online without anything online: the website could not be built
            throw this.bad();
        }
    }

    /** {@code online}: the texts of the view on the website, null when it is not there. */
    private static PageTranslation translation(final TranslationDto draft, final TranslationDto online) {
        final PageTranslation translation = new PageTranslation();
        translation.setSlug(draft.slug());
        translation.setTitle(draft.title().strip());
        translation.setDescription(draft.description());
        if (online != null) {
            translation.restorePublished(online.title(), online.description());
        }
        return translation;
    }

    private List<Revision> revisions(final JsonNode list, final Map<UUID, Page> pages, final SiteLanguages languages, final ContentVersion contentVersion) {
        final List<Revision> revisions = new ArrayList<>();
        for (final JsonNode node : list) {
            final Page page = pages.get(TextRules.uuidOrNull(node.path(ExportJson.PAGE_ID).asString()));
            if (page == null) {
                throw this.bad();
            }
            final ObjectNode translations = this.objectMapper.createObjectNode();
            node.path(ExportJson.TRANSLATIONS).properties().forEach(view -> {
                final JsonNode texts = view.getValue();
                if (!view.getKey().matches(Languages.KEY_PATTERN)) {
                    throw this.bad();
                }
                final TranslationDto valid = this.valid(new TranslationDto(texts.path(PageRevision.SLUG).asString(null), texts.path(PageRevision.TITLE).asString(null),
                        texts.path(PageRevision.DESCRIPTION).asString(null)));
                translations.putObject(view.getKey()).put(PageRevision.SLUG, valid.slug()).put(PageRevision.TITLE, valid.title())
                        .put(PageRevision.DESCRIPTION, valid.description());
            });
            final Set<String> views = this.viewsOf(languages, page.getTranslations().keySet());
            views.addAll(this.names(translations));
            final JsonNode content;
            try {
                content = this.blocks("version", page.getId(), node.path(ExportJson.CONTENT), contentVersion, views);
            } catch (final WebApplicationException exception) {
                // an earlier version the editor would not take any more: left out — the page itself is there, refusing the whole website for it would not help
                Log.warnf("import: a version of page %s left out, its blocks are not valid", page.getId());
                continue;
            }
            final Instant created = this.instant(node.path(ExportJson.CREATED_AT));
            final Instant modified = this.instant(node.path(ExportJson.MODIFIED_AT));
            if (created == null || modified == null) {
                throw this.bad();
            }
            revisions.add(new Revision(this.id(node), page, this.enumOf(RevisionReason.class, node.path(ExportJson.REASON).asString()), translations, content,
                    created, modified));
        }
        return revisions;
    }

    /** The forms and their further recipients; the number of webhooks to set up again (address and secret stay on the server they were made on). */
    private int forms(final JsonNode list, final SiteLanguages languages, final List<Form> forms, final List<FormTarget> targets, final boolean withoutConsent) {
        int webhooks = 0;
        final Set<UUID> ids = new HashSet<>();
        for (final JsonNode node : list) {
            final JsonNode exported = node.path(ExportJson.DEFINITION).deepCopy();
            if (withoutConsent) {
                // older export: the consent was no field yet, the website always asked for it below the fields
                FormDefinition.withConsentAtEnd(exported);
            }
            final FormSaveDto dto = this.valid(new FormSaveDto(node.path(ExportJson.NAME).asString(null), node.path(ExportJson.RECIPIENT_EMAIL).asString(null),
                    exported, null));
            final Form form = new Form();
            form.setId(this.id(node));
            form.setName(dto.name().strip());
            form.setRecipientEmail(TextRules.strippedOrNull(dto.recipientEmail()));
            form.setDefinition(FormDefinition.validate(dto.definition(), languages.views()));
            if (!ids.add(form.getId())) {
                throw this.bad();
            }
            if (hadWebhook(node)) {
                webhooks++;
            }
            forms.add(form);
            for (final JsonNode given : node.path(ExportJson.TARGETS)) {
                final FormTargetDto valid = this.valid(new FormTargetDto(null, given.path(ExportJson.NAME).asString(null),
                        given.path(ExportJson.RECIPIENT_EMAIL).asString(null), null, null, null, false));
                final FormTarget target = new FormTarget();
                target.setId(this.id(given));
                target.setFormId(form.getId());
                target.setName(valid.name().strip());
                target.setRecipientEmail(valid.recipientEmail().strip());
                if (hadWebhook(given)) {
                    webhooks++;
                }
                targets.add(target);
            }
        }
        return webhooks;
    }

    /** Whether a form or recipient had a webhook: marked, or with its address in an export up to version 10. */
    private static boolean hadWebhook(final JsonNode node) {
        return node.path(ExportJson.WEBHOOK).asBoolean(false) || node.hasNonNull(ExportJson.WEBHOOK_URL);
    }

    /** The entries of both menus in their order, each with its level (as the admin sends them); MenuService checks them like a save. */
    private Map<Menu, List<MenuItemDto>> menus(final JsonNode list, final Set<UUID> pages) {
        final Map<UUID, JsonNode> byId = new HashMap<>();
        final Map<UUID, List<JsonNode>> children = new HashMap<>();
        final Map<Menu, List<JsonNode>> roots = new EnumMap<>(Menu.class);
        for (final Menu menu : Menu.values()) {
            roots.put(menu, new ArrayList<>());
        }
        for (final JsonNode node : list) {
            byId.put(this.id(node), node);
        }
        for (final JsonNode node : list) {
            final Menu menu = this.enumOf(Menu.class, node.path(ExportJson.MENU).asString());
            final UUID parent = TextRules.uuidOrNull(node.path(ExportJson.PARENT_ID).asString(null));
            if (parent != null && byId.containsKey(parent)) {
                children.computeIfAbsent(parent, _ -> new ArrayList<>()).add(node);
            } else {
                // its parent went (its page deleted): a main entry, as in the database (ON DELETE SET NULL)
                roots.get(menu).add(node);
            }
        }
        final Map<Menu, List<MenuItemDto>> menus = new EnumMap<>(Menu.class);
        for (final Menu menu : Menu.values()) {
            final List<MenuItemDto> items = new ArrayList<>();
            this.addInOrder(roots.get(menu), 0, children, pages, items);
            menus.put(menu, items);
        }
        return menus;
    }

    private void addInOrder(final List<JsonNode> nodes, final int level, final Map<UUID, List<JsonNode>> children, final Set<UUID> pages,
                            final List<MenuItemDto> items) {
        if (level > MenuItemDto.DEEPEST) {
            throw this.bad();
        }
        final List<JsonNode> sorted = new ArrayList<>(nodes);
        sorted.sort(Comparator.comparingInt(node -> node.path(ExportJson.POSITION).asInt()));
        for (final JsonNode node : sorted) {
            final UUID pageId = TextRules.uuidOrNull(node.path(ExportJson.PAGE_ID).asString(null));
            if (pageId != null && !pages.contains(pageId)) {
                throw this.bad();
            }
            final String url = node.path(ExportJson.URL).asString(null);
            if (url != null && !Urls.isSafe(url)) {
                // a link the website leaves out as well (javascript: …) — with what is below it, the menu keeps its levels
                Log.warnf("import: a menu entry with a link the website does not show left out");
                continue;
            }
            final Map<String, String> labels = new LinkedHashMap<>();
            node.path(ExportJson.LABELS).properties().forEach(label -> labels.put(label.getKey(), label.getValue().asString()));
            items.add(this.valid(new MenuItemDto(labels, pageId, url, level, node.path(ExportJson.ICON).asString(null),
                    node.path(ExportJson.BUTTON).asBoolean(false))));
            this.addInOrder(children.getOrDefault(this.id(node), List.of()), level + 1, children, pages, items);
        }
    }

    private List<PageTemplate> templates(final JsonNode list, final SiteLanguages languages, final ContentVersion contentVersion) {
        final List<PageTemplate> templates = new ArrayList<>();
        for (final JsonNode node : list) {
            final PageTemplate template = new PageTemplate();
            template.setId(this.id(node));
            template.setName(this.templateName(node));
            template.setContent(this.blocks("page template", template.getId(), node.path(ExportJson.CONTENT), contentVersion, languages.views()));
            templates.add(template);
        }
        return templates;
    }

    /** The name of a page template, trimmed: not empty, at most {@link #MAX_TEMPLATE_NAME} characters. */
    String templateName(final JsonNode node) {
        final String name = node.path(ExportJson.NAME).asString("").strip();
        if (name.isEmpty() || name.length() > MAX_TEMPLATE_NAME) {
            throw this.bad();
        }
        return name;
    }

    /**
     * The descriptions of the media the export lists, by id. One may lack its file (gone on the server the export was made on): refusing it would make
     * the whole backup worthless for one picture — {@link ImportService.Report} says how many are missing.
     */
    private Map<UUID, Map<String, String>> altTexts(final JsonNode list) {
        final Map<UUID, Map<String, String>> altTexts = new HashMap<>();
        for (final JsonNode node : list) {
            final UUID id = this.id(node);
            final Map<String, String> texts = new LinkedHashMap<>();
            node.path(ExportJson.ALT_TEXTS).properties().forEach(text -> {
                final String value = text.getValue().asString("");
                if (!text.getKey().matches(Languages.KEY_PATTERN) || value.length() > MediaUpdateDto.MAX_ALT_TEXT) {
                    throw this.bad();
                }
                texts.put(text.getKey(), value);
            });
            altTexts.put(id, texts);
        }
        return altTexts;
    }

    /**
     * The settings kept as they are, each checked; the accessibility statement like its form. A page or form they name that is gone (deleted after it was
     * chosen — the website lives with that) is left out, as the website would find none.
     */
    private Map<String, JsonNode> keptSettings(final JsonNode settings, final Set<UUID> pages, final Set<UUID> forms, final SiteLanguages languages,
                                               final ContentVersion contentVersion, final int formatVersion) {
        final Map<String, JsonNode> kept = new LinkedHashMap<>();
        this.keepChosenPages(kept, settings, pages);
        final JsonNode launch = settings.path(SiteLaunch.KEY);
        if (!launch.isMissingNode()) {
            kept.put(SiteLaunch.KEY, this.legalReminder(launch, pages));
        }
        final JsonNode template = settings.path(CurrentTemplate.KEY);
        if (!template.isMissingNode()) {
            if (!TEMPLATE_KEY.matcher(template.path(KEY).asString("")).matches()) {
                throw this.bad();
            }
            // a key of another server names no template here — CurrentTemplate then finds none
            kept.put(CurrentTemplate.KEY, template);
        }
        final JsonNode statement = settings.path(StatementService.KEY);
        if (!statement.isMissingNode()) {
            kept.put(StatementService.KEY, this.statement(statement, pages, forms, languages, contentVersion));
        }
        // what is not a link to a known platform (a hand-made file) is left out, as the website would not show it
        final JsonNode social = settings.path(SocialService.KEY);
        if (!social.isMissingNode()) {
            kept.put(SocialService.KEY, SocialLinks.stored(SocialLinks.listOf(social)));
        }
        // the footer (ticket #45): an older export has none — the footer is then made from its footer menu, as there
        for (final String key : List.of(FooterJson.DRAFT, FooterJson.PUBLISHED)) {
            final JsonNode footer = settings.path(key);
            if (!footer.isMissingNode() && formatVersion > ExportService.WITHOUT_FOOTER) {
                kept.put(key, this.footer(footer, pages, languages));
            }
        }
        this.keepCustomCss(kept, settings, formatVersion);
        // after all blocks: older ones bring theirs along
        if (!contentVersion.addresses().list().isEmpty()) {
            kept.put(AddressService.KEY, AddressBook.stored(contentVersion.addresses().list()));
        }
        return kept;
    }

    /** The home page and the page in sign language, each only if the page is in the file. */
    private void keepChosenPages(final Map<String, JsonNode> kept, final JsonNode settings, final Set<UUID> pages) {
        for (final String key : List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE)) {
            final JsonNode value = settings.path(key);
            // left out, or null in a file written by hand: none chosen
            if (value.isMissingNode() || value.isNull()) {
                continue;
            }
            final HomePageDto page = this.read(value, HomePageDto.class);
            if (page.pageId() != null && pages.contains(page.pageId())) {
                kept.put(key, value);
            }
        }
    }

    /** The legal pages still to be checked after a template was taken — those in the file. */
    private ObjectNode legalReminder(final JsonNode launch, final Set<UUID> pages) {
        final ObjectNode reminder = this.objectMapper.createObjectNode();
        final ArrayNode legal = reminder.putArray(LEGAL);
        for (final JsonNode id : launch.path(LEGAL)) {
            if (pages.contains(TextRules.uuidOrNull(id.asString()))) {
                legal.add(id.asString());
            }
        }
        return reminder;
    }

    /** Own CSS for experts (ticket #20): checked like one saved in the admin — a file from CaYu always passes, a hand-made one may not. */
    private void keepCustomCss(final Map<String, JsonNode> kept, final JsonNode settings, final int formatVersion) {
        if (settings.hasNonNull(CustomCss.KEY)) {
            kept.put(CustomCss.KEY, this.customCss(settings.get(CustomCss.KEY)));
        } else if (formatVersion > ExportService.WITHOUT_CUSTOM_CSS) {
            // the website of the export had none: the own CSS of this one would change how the imported one looks — kept empty and off
            kept.put(CustomCss.KEY, this.customCssRules.stored(new CustomCssDto("", false)));
        }
    }

    /** The own CSS of the export, checked as when saved (CustomCssRules.problem) — breaking a rule refuses the file. */
    private JsonNode customCss(final JsonNode value) {
        final CustomCssDto given = this.read(value, CustomCssDto.class);
        final String css = CustomCssRules.normalized(given.css());
        if (CustomCssRules.problem(css) != null) {
            throw this.bad();
        }
        final CustomCssDto checked = new CustomCssDto(css, given.active());
        return this.customCssRules.stored(checked);
    }

    /** A footer of the export, checked like one saved in the editor; its legal pages only where they came along. */
    private ObjectNode footer(final JsonNode footer, final Set<UUID> pages, final SiteLanguages languages) {
        try {
            return FooterService.imported(footer, blocks -> this.contentValidator.validateFooter(blocks, languages.views(), FooterService.MAX_BLOCKS),
                    id -> {
                        final UUID page = TextRules.uuidOrNull(id);
                        return pages.contains(page) ? page : null;
                    }, INVALID_FOOTER);
        } catch (final WebApplicationException exception) {
            // the refusal says what was wrong; the whole file is refused as for any part not valid
            Log.debugf("import refused: footer not valid (%s)", exception.getMessage());
            throw this.bad();
        }
    }

    /** The answers of the accessibility statement, its page and form, and the blocks made last time (checked like the blocks of a page). */
    private JsonNode statement(final JsonNode value, final Set<UUID> pages, final Set<UUID> forms, final SiteLanguages languages, final ContentVersion contentVersion) {
        final StatementDto given = this.valid(this.read(value, StatementDto.class));
        final StatementDto statement;
        if (given.pageId() == null || pages.contains(given.pageId())) {
            statement = given;
        } else {
            // its page is gone: the next save makes a new one
            statement = new StatementDto(given.organisation(), given.status(), given.contactName(), given.phone(), given.email(), given.barriers(),
                    given.created(), given.reviewed(), null);
        }
        final ObjectNode checked = this.objectMapper.valueToTree(statement);
        final UUID formId = TextRules.uuidOrNull(value.path(StatementService.FORM_ID).asString(null));
        // its form is gone: the next save makes a new one
        if (formId != null && forms.contains(formId)) {
            checked.put(StatementService.FORM_ID, formId.toString());
        }
        // the blocks made last time are stored as a list
        if (value.path(StatementService.MADE).isArray()) {
            final ObjectNode made = this.objectMapper.createObjectNode();
            made.set(BlockJson.BLOCKS, value.get(StatementService.MADE));
            final JsonNode valid = this.blocks("accessibility statement", statement.pageId(), made, contentVersion, languages.views());
            checked.set(StatementService.MADE, valid.get(BlockJson.BLOCKS));
        }
        return checked;
    }

    /** What the website adds to and ignores of the words of the accessibility hints, per language — saved like in the admin. */
    private List<LanguageWordsDto> words(final JsonNode value, final SiteLanguages languages) {
        final List<LanguageWordsDto> words = new ArrayList<>();
        value.properties().forEach(language -> {
            if (!languages.languages().contains(language.getKey())) {
                // a language the website does not have: AccessibilityWords would refuse it — its words are left out
                return;
            }
            final WordListDto vague = this.read(language.getValue().path(WordKind.VAGUE_LINKS.key()), WordListDto.class);
            final WordListDto empty = this.read(language.getValue().path(WordKind.EMPTY_ALTS.key()), WordListDto.class);
            words.add(this.valid(new LanguageWordsDto(language.getKey(), vague, empty)));
        });
        return words;
    }

    /** The design as stored (every broken value its default), then checked like a save; null: the export has none. */
    private DesignDto design(final JsonNode settings) {
        if (!settings.hasNonNull(SiteSettingsService.DESIGN)) {
            return null;
        }
        final SiteSetting stored = new SiteSetting();
        stored.setValue(settings.get(SiteSettingsService.DESIGN));
        return this.siteSettingsService.checkedDesign(this.siteSettingsService.toDesign(stored));
    }

    // ---- small helpers ----

    /** The views whose texts may stand in blocks: those of the website and those the page has (as PageService allows). */
    private Set<String> viewsOf(final SiteLanguages languages, final Set<String> own) {
        final Set<String> views = new HashSet<>(languages.views());
        views.addAll(own);
        return views;
    }

    private Set<String> names(final JsonNode object) {
        final Set<String> names = new HashSet<>();
        object.properties().forEach(entry -> names.add(entry.getKey()));
        return names;
    }

    /**
     * Blocks checked like a save in the editor, brought up to now first; refused → which ones, in the log for the search of the cause. As a page that was
     * saved before: a block of a component this CaYu does not have (one of another theme) stays as it is — the website does not show it, but it is not
     * lost; every other block is checked in full.
     */
    private JsonNode blocks(final String what, final UUID id, final JsonNode content, final ContentVersion version, final Collection<String> views) {
        try {
            final JsonNode current = this.current(content, version);
            return this.contentValidator.validate(current, current, views);
        } catch (final RuntimeException exception) {
            Log.debugf("import refused: blocks of %s %s (%s)", what, id, exception.getMessage());
            throw exception;
        }
    }

    /** Blocks of an older version of the content brought up to now. */
    private JsonNode current(final JsonNode content, final ContentVersion version) {
        if (!content.isObject()) {
            throw this.bad();
        }
        return ContentSteps.current(content, version.number(), version.addresses());
    }

    /** The addresses of the export (the stored setting), each checked as if it were typed in; an id once. */
    private AddressBook addresses(final JsonNode stored) {
        final JsonNode list = stored.path(AddressBook.LIST);
        if (!stored.isMissingNode() && !list.isArray()) {
            throw this.bad();
        }
        final Set<UUID> ids = new HashSet<>();
        for (final JsonNode address : list) {
            final AddressDto dto = this.valid(this.read(address, AddressDto.class));
            if (dto.id() == null || !ids.add(dto.id())) {
                throw this.bad();
            }
        }
        return new AddressBook(AddressBook.listOf(stored), () -> UUID.randomUUID().toString());
    }

    private UUID id(final JsonNode node) {
        final UUID id = TextRules.uuidOrNull(node.path(ExportJson.ID).asString(null));
        if (id == null) {
            throw this.bad();
        }
        return id;
    }

    private <E extends Enum<E>> E enumOf(final Class<E> type, final String name) {
        try {
            return Enum.valueOf(type, name);
        } catch (final IllegalArgumentException exception) {
            // not one of the values: the file is no export of CaYu
            throw this.bad();
        }
    }

    private Instant instant(final JsonNode value) {
        if (!value.isString()) {
            return null;
        }
        try {
            return Instant.parse(value.asString());
        } catch (final DateTimeParseException exception) {
            // no time: the file is no export of CaYu
            throw this.bad();
        }
    }

    private LocalDate date(final JsonNode value) {
        if (!value.isString()) {
            return null;
        }
        try {
            return LocalDate.parse(value.asString());
        } catch (final DateTimeParseException exception) {
            // no date: the file is no export of CaYu
            throw this.bad();
        }
    }

    private <T> T read(final JsonNode value, final Class<T> type) {
        try {
            return this.objectMapper.treeToValue(value, type);
        } catch (final JacksonException exception) {
            // not of the form written by the export (the message would quote the file)
            throw this.bad();
        }
    }

    /** Checked like the same thing sent by the admin (the annotations of the DTO). */
    private <T> T valid(final T value) {
        if (value == null || !this.validator.validate(value).isEmpty()) {
            throw this.bad();
        }
        return value;
    }

    /** Refused; where in the check in the log (debug), for the search of the cause — never what the file says. */
    private RuntimeException bad() {
        final String where = StackWalker.getInstance().walk(frames -> frames.skip(1).findFirst())
                .map(frame -> frame.getMethodName() + ":" + frame.getLineNumber()).orElse("?");
        Log.debugf("import refused at %s", where);
        return ApiErrors.badRequest(ImportArchive.BAD_FILE);
    }
}
