package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.export.control.ExportPinboard;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.export.control.ExportCalendar;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.LegalSlugs;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.media.boundary.MediaDto;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.media.control.MediaStorage;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.pinboard.entity.PinboardNote;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;

/**
 * The website as an own template, in the format of the built-in ones: pages, menus, forms, the photos they show and the
 * design — in the main language only. Name, address, phone and mail become their {@code [[…]]} again (and are kept as
 * the template's {@code "example"}, to show it with); ids of photos and forms become {@code $media:…}/{@code $form:…}, the coming dates of the calendar
 * come along (TemplateCalendar),
 * links to pages their address. Legal notice and privacy policy are found by their address and marked, so a website
 * made from the template waits for them again (see {@link SiteLaunch}).
 */
@ApplicationScoped
public class SiteTemplateExport {

    /** A language key ("de", "de-x-easy"), see Languages.KEY_PATTERN. */
    private static final Pattern LANGUAGE_KEY = Pattern.compile(Languages.KEY_PATTERN);
    /** Shorter values (a house number …) would replace too much. */
    static final int MIN_BASIC_LENGTH = 3;
    /** Key in the template of the home page, which has no address of its own. */
    private static final String HOME_KEY = "start";
    /** Start of the key of a post, so it never takes the key of a page with the same address: "post-news" beside "news". */
    private static final String POST_KEY = "post-";
    /** Between a key and its number when two would be the same: "team", "team-2", "team-3" … */
    private static final String NUMBER_SEPARATOR = "-";
    /** The number of the second page with the same key — the first keeps it without a number. */
    private static final int SECOND = 2;

    @Inject
    PageRepository pageRepository;

    @Inject
    MenuService menuService;

    @Inject
    FormService formService;

    @Inject
    MediaService mediaService;

    @Inject
    MediaStorage mediaStorage;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    CurrentTemplate currentTemplate;

    @Inject
    ExportCalendar exportCalendar;

    @Inject
    TemplateCalendar templateCalendar;

    @Inject
    ExportPinboard exportPinboard;

    @Inject
    TemplatePinboard templatePinboard;

    @Inject
    TemplateFields templateFields;

    @Inject
    TemplateFooter templateFooter;

    @Inject
    SiteTemplatePreview siteTemplatePreview;

    @Inject
    AuditService auditService;

    /** The version of CaYu (from Gradle). */
    @ConfigProperty(name = "quarkus.application.version", defaultValue = "unknown")
    String cayuVersion;

    @Inject
    ObjectMapper objectMapper;

    /** Everything the template is made of, loaded in one session. */
    record Website(SiteSettingsDto site, DesignDto design, HomePageDto home, List<Page> pages,
                           List<MenuItemDto> main, List<MenuItemDto> footer, List<FormDto> forms, List<MediaDto> media, SiteSetting addresses,
                           ExportCalendar.Calendar calendar, List<PinboardNote> pinboard, List<SocialLinkDto> social, JsonNode footerOnline) {
    }

    /** The template and its photos (file name → bytes), before they are written. */
    private record Made(JsonNode template, Map<String, UUID> photos) {
    }

    /** What is said about the template: name and description as typed, {@code created} = when it was first saved (null: now, a new one). */
    private record About(String name, String description, String created) {

        private About {
            name = name.strip();
            description = description == null ? "" : description.strip();
        }
    }

    /** Saves the website as a new own template — the website then belongs to it; its key. */
    public Uni<String> save(final String name, final String description) {
        return this.kept(new About(name, description, null), made -> this.siteTemplates.save(made.template(), this.photos(made)))
                .call(key -> this.auditService.record(AuditAction.CREATED, AuditEntity.SITE_TEMPLATE, key, name.strip()))
                .invoke(key -> Log.infof("website saved as site template %s", key));
    }

    /** Brings the own template up to date with the website as it is now. */
    public Uni<String> update(final String key, final String name, final String description) {
        final String created = this.siteTemplates.find(key).map(template -> template.path(TemplateJson.CREATED).asString(null)).orElse(null);
        return this.kept(new About(name, description, created), made -> {
            this.siteTemplates.replace(key, made.template(), this.photos(made));
            return key;
        })
                .invoke(this.siteTemplatePreview::forget)
                .call(updated -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_TEMPLATE, updated, name.strip()))
                .invoke(updated -> Log.infof("site template %s updated from the website", updated));
    }

    /**
     * Loads the website, makes the template, writes it on a worker thread (the files), then back on the context, where
     * the website is noted as belonging to it.
     */
    private Uni<String> kept(final About about, final Function<Made, String> write) {
        final Uni<Made> made = this.load().map(loaded -> this.made(loaded, about));
        return Workers.then(made, write).call(this.currentTemplate::remember);
    }

    /** The website as it is now — in its own session, closed before the files are written. */
    @WithSession
    Uni<Website> load() {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once — the calendar first
        final Uni<ExportCalendar.Calendar> calendar = this.exportCalendar.load();
        // the social media links before: a combination takes at most nine
        final Uni<SiteSetting> social = this.siteSettingsService.find(SocialService.KEY);
        // the footer online (ticket #45): an own template carries it whole
        final Uni<SiteSetting> online = this.siteSettingsService.find(FooterJson.PUBLISHED);
        final Uni<List<PinboardNote>> pinboard = this.exportPinboard.load();
        return pinboard.flatMap(notes -> online.flatMap(footerOnline -> social.flatMap(links -> calendar.flatMap(found -> Uni.combine().all().unis(this.siteSettingsService.getSite(),
                        this.siteSettingsService.getDesign(), this.siteSettingsService.getHomePage(), this.pageRepository.findAllOldestFirst(),
                        this.menuService.find(Menu.MAIN), this.menuService.find(Menu.FOOTER), this.formService.findAll(), this.mediaService.findAll(),
                        this.siteSettingsService.find(AddressService.KEY))
                .usingConcurrencyOf(1)
                .with((site, design, home, pages, main, footer, forms, media, addresses) -> new Website(site, design, home, pages, main, footer, forms, media,
                        addresses, found, notes, SocialService.links(links), footerOnline == null ? null : footerOnline.getValue()))))));
    }

    /** The photos of the template from the media (file name → bytes). */
    private Map<String, byte[]> photos(final Made made) {
        final Map<String, byte[]> photos = new LinkedHashMap<>();
        made.photos().forEach((file, id) -> {
            final Optional<Path> stored = this.mediaStorage.file(id, null);
            if (stored.isEmpty()) {
                throw new IllegalStateException("file of medium " + id + " missing");
            }
            try {
                photos.put(file, Files.readAllBytes(stored.get()));
            } catch (final IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
        return photos;
    }

    private Made made(final Website website, final About about) {
        final String language = website.site().defaultLanguage();
        final List<Page> pages = this.ordered(website, language);
        if (pages.isEmpty()) {
            throw ApiErrors.conflict("siteTemplate.nothingToSave");
        }
        final Map<UUID, String> pageKeys = this.pageKeys(pages, language);
        final TemplateFields.Refs refs = this.refs(website, pages);

        final ObjectNode template = this.head(about, language);
        final ArrayNode pageList = this.objectMapper.createArrayNode();
        for (final Page page : pages) {
            final ObjectNode entry = this.page(page, pageKeys.get(page.getId()), language, refs);
            pageList.add(entry);
        }
        // the footer before the photos: it may show some too
        if (website.footerOnline() != null) {
            template.set(TemplateJson.FOOTER, this.templateFooter.written(website.footerOnline(), pageKeys, refs));
        }
        // after the pages: they say which photos and forms are used
        this.putShown(template, website, pageKeys, refs);
        template.put(TemplateJson.HOME, this.homeKey(website.home().pageId(), pageKeys));
        template.set(TemplateJson.PAGES, pageList);
        final ObjectNode menus = template.putObject(TemplateJson.MENUS);
        menus.set(Menu.MAIN.name(), this.menu(website.main(), language, pageKeys));
        menus.set(Menu.FOOTER.name(), this.menu(website.footer(), language, pageKeys));
        if (!refs.usedImages.isEmpty()) {
            template.put(TemplateJson.PHOTO, this.templateFields.fileOf(refs.usedImages.getFirst(), refs));
        }
        final Map<String, String> basics = this.basics(website, refs.addresses);
        final Map<String, UUID> photos = new LinkedHashMap<>();
        refs.usedImages.forEach(id -> photos.put(this.templateFields.fileOf(id, refs), id));
        return new Made(this.withExample(template, basics, about), photos);
    }

    /** The key of each page in the template, from its address. */
    private Map<UUID, String> pageKeys(final List<Page> pages, final String language) {
        final Map<UUID, String> keys = new LinkedHashMap<>();
        for (final Page page : pages) {
            final String slug = page.getTranslations().get(language).getSlug();
            keys.put(page.getId(), this.uniqueKey(slug, page.getType(), keys.values()));
        }
        return keys;
    }

    /** What the blocks may name by its id: photos, forms, pages, addresses and categories of dates. */
    private TemplateFields.Refs refs(final Website website, final List<Page> pages) {
        final String language = website.site().defaultLanguage();
        final Map<UUID, MediaDto> images = new LinkedHashMap<>();
        website.media().stream().filter(medium -> TemplatePhotos.ending(medium.mimeType()).isPresent())
                .forEach(medium -> images.put(medium.id(), medium));
        final Map<UUID, FormDto> forms = new LinkedHashMap<>();
        website.forms().forEach(form -> forms.put(form.id(), form));
        final Map<String, String> pageAddresses = this.pageAddresses(pages, website.home().pageId(), language);
        final AddressBook addresses = AddressService.book(website.addresses());
        final Map<UUID, String> categoryKeys = this.templateCalendar.categoryKeys(website.calendar(), language);
        return new TemplateFields.Refs(language, images, forms, pageAddresses, addresses, categoryKeys);
    }

    /** Where a link to a page ({@code page:<id>}) leads on the website. */
    private Map<String, String> pageAddresses(final List<Page> pages, final UUID home, final String language) {
        final SitePaths paths = SitePaths.of(language);
        final Map<String, String> addresses = new LinkedHashMap<>();
        for (final Page page : pages) {
            final String slug = page.getTranslations().get(language).getSlug();
            final String address = page.getId().equals(home) ? paths.home(language) : paths.of(page.getType(), slug, language);
            addresses.put(Urls.PAGE_PREFIX + page.getId(), address);
        }
        return addresses;
    }

    /** The beginning of the template: its format, name, description, language and dates. */
    private ObjectNode head(final About about, final String language) {
        final ObjectNode template = TemplateFormat.stamped(this.objectMapper.createObjectNode());
        // only to know later which CaYu made it — what is read depends on the format's version
        template.put(TemplateJson.CAYU_VERSION, this.cayuVersion);
        template.put(TemplateJson.NAME, about.name());
        template.put(TemplateJson.DESCRIPTION, about.description());
        template.put(TemplateJson.LANGUAGE, language);
        final String now = Instant.now().toString();
        if (about.created() == null) {
            template.put(TemplateJson.CREATED, now);
        } else {
            template.put(TemplateJson.CREATED, about.created());
            template.put(TemplateJson.UPDATED, now);
        }
        return template;
    }

    /** What the pages and the footer show: addresses, social media links, the design, photos, forms, the calendar and the pinboard. */
    private void putShown(final ObjectNode template, final Website website, final Map<UUID, String> pageKeys, final TemplateFields.Refs refs) {
        // before the photos: a note may show one too
        final ArrayNode pinboard = this.templatePinboard.written(website.pinboard(), refs);
        final ArrayNode media = this.media(refs);
        // before the addresses: a form may name some too
        final ArrayNode forms = this.forms(refs, pageKeys);
        if (!refs.usedAddresses.isEmpty()) {
            template.set(TemplateJson.ADDRESSES, this.templateFields.addresses(refs));
        }
        if (!website.social().isEmpty()) {
            template.set(TemplateJson.SOCIAL, SocialLinks.written(website.social()));
        }
        template.set(TemplateJson.DESIGN, this.design(website.design()));
        template.set(TemplateJson.MEDIA, media);
        template.set(TemplateJson.FORMS, forms);
        final ObjectNode calendar = this.templateCalendar.written(website.calendar(), refs.language, refs.categoryKeys);
        if (calendar != null) {
            template.set(TemplateJson.CALENDAR, calendar);
        }
        if (!pinboard.isEmpty()) {
            template.set(TemplateJson.PINBOARD, pinboard);
        }
    }

    /** The home page, if it is among the pages; else the first of them. */
    private String homeKey(final UUID home, final Map<UUID, String> pageKeys) {
        if (home != null && pageKeys.containsKey(home)) {
            return pageKeys.get(home);
        }
        return pageKeys.values().iterator().next();
    }

    /** The template with {@code [[…]]} for the basics, which are kept as its example. */
    private JsonNode withExample(final ObjectNode template, final Map<String, String> basics, final About about) {
        final ObjectNode result = (ObjectNode) this.withPlaceholders(template, basics);
        final JsonNode example = this.objectMapper.valueToTree(basics);
        result.set(TemplateJson.EXAMPLE, example);
        // the template's own name and description as typed — "Praxis Dr. Muster modern" stays so, not "[[Name]] modern"
        result.put(TemplateJson.NAME, about.name());
        result.put(TemplateJson.DESCRIPTION, about.description());
        return result;
    }

    /** The home page first, then those of the main menu, then the rest — pages without the main language are left out. */
    private List<Page> ordered(final Website website, final String language) {
        final List<UUID> order = new ArrayList<>();
        if (website.home().pageId() != null) {
            order.add(website.home().pageId());
        }
        website.main().forEach(item -> order.add(item.pageId()));
        website.footer().forEach(item -> order.add(item.pageId()));
        final Comparator<Page> byMenu = Comparator.comparingInt(page -> {
            final int index = order.indexOf(page.getId());
            return index < 0 ? Integer.MAX_VALUE : index;
        });
        return website.pages().stream()
                .filter(page -> page.getTranslations().get(language) != null)
                .sorted(byMenu)
                .toList();
    }

    private String uniqueKey(final String slug, final PageType type, final Collection<String> taken) {
        // the home page has no slug of its own
        final String name;
        if (slug == null || slug.isBlank()) {
            name = HOME_KEY;
        } else {
            name = slug;
        }
        final String base = switch (type) {
            case POST -> POST_KEY + name;
            case PAGE -> name;
        };
        String key = base;
        int number = SECOND;
        while (taken.contains(key)) {
            key = base + NUMBER_SEPARATOR + number++;
        }
        return key;
    }

    private ObjectNode page(final Page page, final String key, final String language, final TemplateFields.Refs refs) {
        final PageTranslation translation = page.getTranslations().get(language);
        final ObjectNode result = this.objectMapper.createObjectNode();
        result.put(TemplateJson.KEY, key);
        if (page.getType() != PageType.PAGE) {
            result.put(TemplateJson.TYPE, page.getType().name());
        }
        result.put(TemplateJson.SLUG, translation.getSlug() == null ? key : translation.getSlug());
        result.put(TemplateJson.TITLE, translation.getTitle());
        if (translation.getDescription() != null && !translation.getDescription().isBlank()) {
            result.put(TemplateJson.DESCRIPTION, translation.getDescription());
        }
        if (translation.getSlug() != null && LegalSlugs.isLegal(translation.getSlug())) {
            result.put(TemplateJson.LEGAL, true);
        }
        final ArrayNode blocks = result.putArray(BlockJson.BLOCKS);
        for (final JsonNode block : page.getContent().path(BlockJson.BLOCKS)) {
            // the easy-language blocks belong to a language view a template does not have
            if (BlockJson.SHOW_EASY.equals(block.path(BlockJson.SHOW).asString())) {
                continue;
            }
            // a block of a program next to CaYu (a shop) means nothing on another website, which may not have that program
            if (block.path(BlockJson.TYPE).asString().startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                continue;
            }
            final ObjectNode copy = (ObjectNode) block.deepCopy();
            copy.remove(BlockJson.SHOW);
            this.componentRegistry.find(copy.path(BlockJson.TYPE).asString()).ifPresent(schema -> {
                if (copy.path(BlockJson.DATA).isObject()) {
                    this.templateFields.fields(schema.fields(), (ObjectNode) copy.path(BlockJson.DATA), refs);
                }
            });
            blocks.add(copy);
        }
        return result;
    }

    private ArrayNode media(final TemplateFields.Refs refs) {
        final ArrayNode media = this.objectMapper.createArrayNode();
        for (final UUID id : refs.usedImages) {
            final ObjectNode photo = media.addObject();
            photo.put(TemplateJson.KEY, this.templateFields.mediaKey(id, refs));
            photo.put(TemplateJson.FILE, this.templateFields.fileOf(id, refs));
            final Map<String, String> alt = refs.images.get(id).altTexts();
            photo.put(TemplateJson.ALT, alt == null ? "" : alt.getOrDefault(refs.language, ""));
        }
        return media;
    }

    /** The forms the pages show; who gets the answers is asked when the template is applied. */
    private ArrayNode forms(final TemplateFields.Refs refs, final Map<UUID, String> pageKeys) {
        final ArrayNode forms = this.objectMapper.createArrayNode();
        for (final UUID id : refs.usedForms) {
            final FormDto form = refs.forms.get(id);
            final ObjectNode entry = forms.addObject();
            entry.put(TemplateJson.KEY, this.templateFields.formKey(id, refs));
            entry.put(TemplateJson.NAME, form.name());
            final ObjectNode definition = (ObjectNode) form.definition().deepCopy();
            final UUID consent = TextRules.uuidOrNull(definition.path(FormJson.CONSENT_PAGE_ID).asString(null));
            definition.remove(FormJson.CONSENT_PAGE_ID);
            if (consent != null && pageKeys.containsKey(consent)) {
                entry.put(TemplateJson.CONSENT_PAGE, pageKeys.get(consent));
            }
            final ArrayNode links = this.pageLinksOf(definition, pageKeys, refs.language);
            if (!links.isEmpty()) {
                entry.set(TemplateJson.LINKS, links);
            }
            final JsonNode texts = this.onlyLanguage(definition, refs.language);
            entry.set(TemplateJson.DEFINITION, this.templateFields.withAddresses(texts, refs));
        }
        return forms;
    }

    /**
     * The pages checkboxes link ("I accept the terms"), taken out of the fields: named by their key in the template, so
     * the link leads to the same page wherever the template is applied. A page that does not come along: no link.
     */
    private ArrayNode pageLinksOf(final ObjectNode definition, final Map<UUID, String> pageKeys, final String language) {
        final ArrayNode links = this.objectMapper.createArrayNode();
        for (final ObjectNode field : FormDefinition.fields(definition)) {
            final UUID page = TextRules.uuidOrNull(field.path(FormJson.LINK_PAGE_ID).asString(null));
            final JsonNode label = field.path(FormJson.LINK_LABEL);
            field.remove(FormJson.LINK_PAGE_ID);
            field.remove(FormJson.LINK_LABEL);
            if (page != null && pageKeys.containsKey(page)) {
                final ObjectNode link = links.addObject().put(TemplateJson.FIELD, field.path(FormJson.ID).asString()).put(TemplateJson.PAGE, pageKeys.get(page));
                if (label.hasNonNull(language)) {
                    link.put(TemplateJson.LABEL, label.get(language).asString());
                }
            }
        }
        return links;
    }

    /** Texts of a form ({@code {"de": …, "en": …}}) in the main language only. */
    private JsonNode onlyLanguage(final JsonNode node, final String language) {
        if (node.isObject()) {
            final ObjectNode object = (ObjectNode) node;
            final List<String> keys = new ArrayList<>();
            object.propertyNames().iterator().forEachRemaining(keys::add);
            final boolean texts = object.has(language) && keys.stream().allMatch(key -> LANGUAGE_KEY.matcher(key).matches());
            if (texts) {
                final JsonNode text = object.get(language);
                object.removeAll();
                object.set(language, text);
                return object;
            }
            object.properties().forEach(entry -> this.onlyLanguage(entry.getValue(), language));
        } else if (node.isArray()) {
            node.forEach(item -> this.onlyLanguage(item, language));
        }
        return node;
    }

    private ArrayNode menu(final List<MenuItemDto> items, final String language, final Map<UUID, String> pageKeys) {
        final ArrayNode menu = this.objectMapper.createArrayNode();
        for (final MenuItemDto item : items) {
            final String label = item.labels().get(language);
            final boolean page = item.pageId() != null && pageKeys.containsKey(item.pageId());
            if (label == null || (!page && (item.url() == null || Urls.isPageLink(item.url())))) {
                continue;
            }
            final ObjectNode entry = menu.addObject();
            // an entry leads to one of two: a page of the website (by its key in the template — the id means nothing elsewhere) or an address
            if (page) {
                entry.put(TemplateJson.PAGE, pageKeys.get(item.pageId()));
            } else {
                entry.put(TemplateJson.URL, item.url());
            }
            entry.put(TemplateJson.LABEL, label);
            if (item.level() > 0) {
                entry.put(TemplateJson.LEVEL, item.level());
            }
            if (item.icon() != null) {
                entry.put(TemplateJson.ICON, item.icon());
            }
            if (item.button()) {
                entry.put(TemplateJson.BUTTON, true);
            }
        }
        return menu;
    }

    /** The look, without the logo (that is the website's own). */
    private JsonNode design(final DesignDto design) {
        final ObjectNode json = this.objectMapper.valueToTree(design);
        json.remove(SiteJson.LOGO_ID);
        json.remove(SiteJson.SHOW_NAME);
        return json;
    }

    /** Name, address, phone and mail of the website: its name, and its main address (the name of that is the website's). */
    private Map<String, String> basics(final Website website, final AddressBook addresses) {
        final Map<String, String> basics = new LinkedHashMap<>();
        basics.put(ContactField.NAME.placeholder(), website.site().name());
        final ObjectNode main = addresses.main();
        if (main == null) {
            return basics;
        }
        for (final ContactField field : ContactField.values()) {
            final String value = main.path(field.key()).asString(null);
            if (field != ContactField.NAME && value != null && !value.isBlank()) {
                basics.put(field.placeholder(), value.strip());
            }
        }
        return basics;
    }

    /** The basics back to their {@code [[…]]} — the longest first, so a name inside another stays whole. */
    JsonNode withPlaceholders(final JsonNode template, final Map<String, String> basics) {
        try {
            String json = this.objectMapper.writeValueAsString(template);
            final List<Map.Entry<String, String>> longestFirst = new ArrayList<>(basics.entrySet());
            longestFirst.sort(Comparator.comparingInt((Map.Entry<String, String> entry) -> entry.getValue().length()).reversed());
            final Set<String> done = new HashSet<>();
            for (final Map.Entry<String, String> basic : longestFirst) {
                if (basic.getValue().length() < MIN_BASIC_LENGTH || !done.add(basic.getValue())) {
                    continue;
                }
                final String quoted = this.objectMapper.writeValueAsString(basic.getValue());
                final String text = quoted.substring(1, quoted.length() - 1);
                // the value as a whole, not inside a longer word or number: "12345" ✓ in "12345 Musterstadt", ✗ in "tel:+4930123456";
                // "Berlin" ✓ in "in Berlin.", ✗ in "Berliner Straße"
                final Pattern whole = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(text) + "(?![\\p{L}\\p{N}])");
                json = whole.matcher(json).replaceAll(Matcher.quoteReplacement("[[" + basic.getKey() + "]]"));
            }
            return this.objectMapper.readTree(json);
        } catch (final JacksonException exception) {
            throw new IllegalStateException(exception);
        }
    }

}
