package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.common.Workers;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.export.control.ExportCalendar;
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
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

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

    /** Addresses of a legal notice or privacy policy — those pages must be checked before a new website goes online. */
    private static final Set<String> LEGAL_SLUGS = Set.of("impressum", "imprint", "legal-notice", "datenschutz",
            "datenschutzerklaerung", "privacy", "privacy-policy");
    /** A language key ("de", "de-x-easy"), see Languages.KEY_PATTERN. */
    private static final Pattern LANGUAGE_KEY = Pattern.compile(Languages.KEY_PATTERN);
    /** Shorter values (a house number …) would replace too much. */
    private static final int MIN_BASIC_LENGTH = 3;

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

    /** The version of CaYu (from Gradle). */
    @ConfigProperty(name = "quarkus.application.version", defaultValue = "unknown")
    String cayuVersion;

    @Inject
    ObjectMapper objectMapper;

    /** Everything the template is made of, loaded in one session. */
    record Website(SiteSettingsDto site, DesignDto design, HomePageDto home, List<Page> pages,
                           List<MenuItemDto> main, List<MenuItemDto> footer, List<FormDto> forms, List<MediaDto> media, SiteSetting addresses,
                           ExportCalendar.Calendar calendar) {
    }

    /** The template and its photos (file name → bytes), before they are written. */
    private record Made(JsonNode template, Map<String, UUID> photos) {
    }

    /** Saves the website as a new own template — the website then belongs to it; its key. */
    public Uni<String> save(final String name, final String description) {
        return this.kept(name, description, null, made -> this.siteTemplates.save(made.template(), this.photos(made)))
                .invoke(key -> Log.infof("website saved as site template %s", key));
    }

    /** Brings the own template up to date with the website as it is now. */
    public Uni<String> update(final String key, final String name, final String description) {
        final String created = this.siteTemplates.find(key).map(template -> template.path(TemplateJson.CREATED).asText(null)).orElse(null);
        return this.kept(name, description, created, made -> {
            this.siteTemplates.replace(key, made.template(), this.photos(made));
            return key;
        }).invoke(updated -> Log.infof("site template %s updated from the website", updated));
    }

    /**
     * Loads the website, makes the template, writes it on a worker thread (the files), then back on the context, where
     * the website is noted as belonging to it.
     */
    private Uni<String> kept(final String name, final String description, final String created, final Function<Made, String> write) {
        final Uni<Made> made = this.load().map(loaded -> this.made(loaded, name, description, created));
        return Workers.then(made, write).call(this.currentTemplate::remember);
    }

    /** The website as it is now — in its own session, closed before the files are written. */
    @WithSession
    Uni<Website> load() {
        // one after another (concurrency 1): all queries share one database session, which takes no two at once — the calendar first
        final Uni<ExportCalendar.Calendar> calendar = this.exportCalendar.load();
        return calendar.flatMap(found -> Uni.combine().all().unis(this.siteSettingsService.getSite(), this.siteSettingsService.getDesign(),
                        this.siteSettingsService.getHomePage(), this.pageRepository.findAllOldestFirst(), this.menuService.find(Menu.MAIN),
                        this.menuService.find(Menu.FOOTER), this.formService.findAll(), this.mediaService.findAll(), this.siteSettingsService.find(AddressService.KEY))
                .usingConcurrencyOf(1)
                .with((site, design, home, pages, main, footer, forms, media, addresses) -> new Website(site, design, home, pages, main, footer, forms, media,
                        addresses, found)));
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

    private Made made(final Website website, final String name, final String description, final String created) {
        final String language = website.site().defaultLanguage();
        final List<Page> pages = this.ordered(website, language);
        if (pages.isEmpty()) {
            throw ApiErrors.conflict("siteTemplate.nothingToSave");
        }
        final SitePaths paths = SitePaths.of(language);
        final UUID home = website.home().pageId();
        final Map<UUID, String> pageKeys = new LinkedHashMap<>();
        final Map<String, String> pageAddresses = new LinkedHashMap<>();
        for (final Page page : pages) {
            final PageTranslation translation = page.getTranslations().get(language);
            final String key = this.uniqueKey(translation.getSlug(), page.getType(), pageKeys.values());
            pageKeys.put(page.getId(), key);
            pageAddresses.put(Urls.PAGE_PREFIX + page.getId(), page.getId().equals(home)
                    ? paths.home(language) : paths.of(page.getType(), translation.getSlug(), language));
        }
        final Map<UUID, MediaDto> images = new LinkedHashMap<>();
        website.media().stream().filter(medium -> TemplatePhotos.ending(medium.mimeType()).isPresent())
                .forEach(medium -> images.put(medium.id(), medium));
        final Map<UUID, FormDto> forms = new LinkedHashMap<>();
        website.forms().forEach(form -> forms.put(form.id(), form));
        final AddressBook addresses = AddressService.book(website.addresses());
        final Map<UUID, String> categoryKeys = this.templateCalendar.categoryKeys(website.calendar(), language);
        final Refs refs = new Refs(language, images, forms, pageAddresses, addresses, categoryKeys);

        final ObjectNode template = TemplateFormat.stamped(this.objectMapper.createObjectNode());
        // only to know later which CaYu made it — what is read depends on the format's version
        template.put(TemplateJson.CAYU_VERSION, this.cayuVersion);
        template.put(TemplateJson.NAME, name.strip());
        template.put(TemplateJson.DESCRIPTION, description == null ? "" : description.strip());
        template.put(TemplateJson.LANGUAGE, language);
        template.put(TemplateJson.CREATED, created != null ? created : Instant.now().toString());
        if (created != null) {
            template.put(TemplateJson.UPDATED, Instant.now().toString());
        }
        final ArrayNode pageList = this.objectMapper.createArrayNode();
        for (final Page page : pages) {
            final ObjectNode entry = this.page(page, pageKeys.get(page.getId()), language, refs);
            pageList.add(entry);
        }
        // after the pages: they say which photos and forms are used
        final JsonNode design = this.design(website.design());
        final ArrayNode media = this.media(refs);
        final ArrayNode formList = this.forms(refs, pageKeys);
        if (!refs.usedAddresses.isEmpty()) {
            template.set(TemplateJson.ADDRESSES, this.addresses(refs));
        }
        template.set(TemplateJson.DESIGN, design);
        template.set(TemplateJson.MEDIA, media);
        template.set(TemplateJson.FORMS, formList);
        final ObjectNode calendar = this.templateCalendar.written(website.calendar(), language, categoryKeys);
        if (calendar != null) {
            template.set(TemplateJson.CALENDAR, calendar);
        }
        // the home page, if it is among the pages; else the first of them
        final String homeKey;
        if (home != null && pageKeys.containsKey(home)) {
            homeKey = pageKeys.get(home);
        } else {
            homeKey = pageKeys.values().iterator().next();
        }
        template.put(TemplateJson.HOME, homeKey);
        template.set(TemplateJson.PAGES, pageList);
        final ObjectNode menus = template.putObject(TemplateJson.MENUS);
        final ArrayNode main = this.menu(website.main(), language, pageKeys);
        final ArrayNode footer = this.menu(website.footer(), language, pageKeys);
        menus.set(Menu.MAIN.name(), main);
        menus.set(Menu.FOOTER.name(), footer);
        if (!refs.usedImages.isEmpty()) {
            template.put(TemplateJson.PHOTO, this.fileOf(refs.usedImages.getFirst(), refs));
        }
        final Map<String, String> basics = this.basics(website, addresses);
        final JsonNode withPlaceholders = this.withPlaceholders(template, basics);
        final JsonNode example = this.objectMapper.valueToTree(basics);
        ((ObjectNode) withPlaceholders).set(TemplateJson.EXAMPLE, example);
        // the template's own name and description as typed — "Praxis Dr. Muster modern" stays so, not "[[Name]] modern"
        ((ObjectNode) withPlaceholders).put(TemplateJson.NAME, name.strip());
        ((ObjectNode) withPlaceholders).put(TemplateJson.DESCRIPTION, description == null ? "" : description.strip());
        final Map<String, UUID> photos = new LinkedHashMap<>();
        refs.usedImages.forEach(id -> photos.put(this.fileOf(id, refs), id));
        return new Made(withPlaceholders, photos);
    }

    /** Ids of what the pages use, collected while they are written. */
    private static final class Refs {
        final String language;
        final Map<UUID, MediaDto> images;
        final Map<UUID, FormDto> forms;
        final Map<String, String> pageAddresses;
        final AddressBook addresses;
        /** The categories of dates the template brings, by their key ({@code c1}). */
        final Map<UUID, String> categoryKeys;
        final List<UUID> usedImages = new ArrayList<>();
        final List<UUID> usedForms = new ArrayList<>();
        /** Addresses besides the main one, in the order the pages show them — their key in the template is {@code a1}, {@code a2} … by it. */
        final List<String> usedAddresses = new ArrayList<>();

        Refs(final String language, final Map<UUID, MediaDto> images, final Map<UUID, FormDto> forms,
             final Map<String, String> pageAddresses, final AddressBook addresses, final Map<UUID, String> categoryKeys) {
            this.language = language;
            this.categoryKeys = categoryKeys;
            this.images = images;
            this.forms = forms;
            this.pageAddresses = pageAddresses;
            this.addresses = addresses;
        }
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
            name = "start";
        } else {
            name = slug;
        }
        final String base = switch (type) {
            case POST -> "post-" + name;
            case PAGE -> name;
        };
        String key = base;
        int number = 2;
        while (taken.contains(key)) {
            key = base + "-" + number++;
        }
        return key;
    }

    private ObjectNode page(final Page page, final String key, final String language, final Refs refs) {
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
        if (translation.getSlug() != null && LEGAL_SLUGS.contains(translation.getSlug())) {
            result.put(TemplateJson.LEGAL, true);
        }
        final ArrayNode blocks = result.putArray(BlockJson.BLOCKS);
        for (final JsonNode block : page.getContent().path(BlockJson.BLOCKS)) {
            // the easy-language blocks belong to a language view a template does not have
            if (BlockJson.SHOW_EASY.equals(block.path(BlockJson.SHOW).asText())) {
                continue;
            }
            // a block of a program next to CaYu (a shop) means nothing on another website, which may not have that program
            if (block.path(BlockJson.TYPE).asText().startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                continue;
            }
            final ObjectNode copy = block.deepCopy();
            copy.remove(BlockJson.SHOW);
            this.componentRegistry.find(copy.path(BlockJson.TYPE).asText()).ifPresent(schema -> {
                if (copy.path(BlockJson.DATA).isObject()) {
                    this.fields(schema.fields(), (ObjectNode) copy.path(BlockJson.DATA), refs);
                }
            });
            blocks.add(copy);
        }
        return result;
    }

    /** Texts in the main language only; photos, forms and links to pages as the template writes them. */
    private void fields(final Map<String, FieldSchema> fields, final ObjectNode data, final Refs refs) {
        final List<String> names = new ArrayList<>();
        data.fieldNames().forEachRemaining(names::add);
        for (final String name : names) {
            final FieldSchema field = fields.get(name);
            JsonNode value = data.get(name);
            if (field == null || value == null || value.isNull()) {
                continue;
            }
            if (field.translatable()) {
                if (!value.isObject() || !value.has(refs.language)) {
                    data.remove(name);
                    continue;
                }
                final ObjectNode only = this.objectMapper.createObjectNode();
                only.set(refs.language, value.get(refs.language));
                data.set(name, only);
                value = only.get(refs.language);
            }
            final JsonNode replaced = this.value(field, value, refs);
            if (replaced == null) {
                data.remove(name);
            } else if (field.translatable()) {
                ((ObjectNode) data.get(name)).set(refs.language, replaced);
            } else {
                data.set(name, replaced);
            }
        }
    }

    /**
     * The value as the template writes it; null to leave it out (a target of a form, posts chosen by hand …). Every kind of field has its case —
     * a new kind does not compile until it says how it is exported.
     */
    private JsonNode value(final FieldSchema field, final JsonNode value, final Refs refs) {
        return switch (field.kind()) {
            case LIST -> this.list(field, value, refs);
            case MEDIA -> this.reference(value, refs.images.keySet(), refs.usedImages, TemplateJson.MEDIA_REF, id -> this.mediaKey(id, refs));
            case FORM -> this.reference(value, refs.forms.keySet(), refs.usedForms, TemplateJson.FORM_REF, id -> this.formKey(id, refs));
            // further targets of a form stay with the website (addresses, secrets); posts are chosen by hand by their id
            case TARGET, POSTS -> null;
            case CATEGORIES -> this.categories(value, refs);
            case ADDRESS -> this.address(value, refs);
            case URL -> this.pageAddress(value, refs);
            case RICHTEXT -> this.withAddresses(value, refs);
            // the same on every website
            case TEXT, MULTILINE, NUMBER, BOOLEAN, CHOICE, EMAIL, PHONE, TIME, DATE, ICON -> value;
        };
    }

    /** Categories of dates by their key in the template ({@code $category:c1}); one the template does not bring is left out — none left: all dates. */
    private JsonNode categories(final JsonNode value, final Refs refs) {
        final ArrayNode keys = this.objectMapper.createArrayNode();
        for (final JsonNode id : value) {
            final UUID category = TextRules.uuidOrNull(id.asText());
            if (category != null && refs.categoryKeys.containsKey(category)) {
                keys.add(TemplateJson.CATEGORY_REF + refs.categoryKeys.get(category));
            }
        }
        if (keys.isEmpty()) {
            return null;
        }
        return keys;
    }

    /** Each entry of a list with its own fields, as the template writes them. */
    private JsonNode list(final FieldSchema field, final JsonNode value, final Refs refs) {
        if (value.isArray()) {
            value.forEach(item -> {
                if (item.isObject()) {
                    this.fields(field.fields(), (ObjectNode) item, refs);
                }
            });
        }
        return value;
    }

    /**
     * A photo or a form by its key in the template ({@code $media:m1}, {@code $form:f1}) instead of its id — the id means nothing elsewhere.
     * One the template does not bring (deleted, not shared) is left out; each comes along once.
     */
    private JsonNode reference(final JsonNode value, final Set<UUID> known, final List<UUID> used, final String prefix, final Function<UUID, String> key) {
        final UUID id = TextRules.uuidOrNull(value.asText());
        if (id == null || !known.contains(id)) {
            return null;
        }
        if (!used.contains(id)) {
            used.add(id);
        }
        return this.objectMapper.getNodeFactory().textNode(prefix + key.apply(id));
    }

    /**
     * An address of the website as the template names it: none for the main one (the template makes it from the basics) or one that is gone,
     * {@code $address:a2} for the others — they come along in the template.
     */
    private JsonNode address(final JsonNode value, final Refs refs) {
        final ObjectNode shown = refs.addresses.shown(value.asText());
        if (shown == null || shown == refs.addresses.main()) {
            return null;
        }
        final String id = shown.path(AddressBook.ID).asText();
        if (!refs.usedAddresses.contains(id)) {
            refs.usedAddresses.add(id);
        }
        return this.objectMapper.getNodeFactory().textNode(TemplateJson.ADDRESS_REF + addressKey(refs.usedAddresses.indexOf(id)));
    }

    /** The addresses besides the main one that the pages show, each with its key. */
    private ArrayNode addresses(final Refs refs) {
        final ArrayNode list = this.objectMapper.createArrayNode();
        for (int index = 0; index < refs.usedAddresses.size(); index++) {
            final ObjectNode entry = list.addObject();
            entry.put(TemplateJson.KEY, addressKey(index));
            entry.setAll(AddressBook.values(refs.addresses.find(refs.usedAddresses.get(index))));
        }
        return list;
    }

    private static String addressKey(final int index) {
        return "a" + (index + 1);
    }

    /** A link to a page of this website ({@code page:<id>}) as the page's address in the template; other addresses as they are. */
    private JsonNode pageAddress(final JsonNode value, final Refs refs) {
        if (!Urls.isPageLink(value.asText())) {
            return value;
        }
        final String address = refs.pageAddresses.get(value.asText());
        return address == null ? null : this.objectMapper.getNodeFactory().textNode(address);
    }

    /**
     * Links to pages ({@code page:<id>}) in formatted text — anywhere in {@code node} — as the pages' addresses: the ids
     * of this website mean nothing elsewhere, the addresses come along with the pages.
     */
    private JsonNode withAddresses(final JsonNode node, final Refs refs) {
        return switch (node.getNodeType()) {
            case STRING -> this.textWithAddresses(node, refs);
            case OBJECT -> this.objectWithAddresses(node, refs);
            case ARRAY -> this.arrayWithAddresses(node, refs);
            // nothing that can hold a link
            case BINARY, BOOLEAN, MISSING, NULL, NUMBER, POJO -> node;
        };
    }

    /** A text with every {@code page:<id>} replaced by the page's address; one without a link as it is. */
    private JsonNode textWithAddresses(final JsonNode text, final Refs refs) {
        if (!text.asText().contains(Urls.PAGE_PREFIX)) {
            return text;
        }
        String html = text.asText();
        for (final Map.Entry<String, String> page : refs.pageAddresses.entrySet()) {
            html = html.replace(page.getKey(), page.getValue());
        }
        return this.objectMapper.getNodeFactory().textNode(html);
    }

    /** A copy of the object, each value with the addresses (a text per view: {@code {"de": "…", "en": "…"}}). */
    private JsonNode objectWithAddresses(final JsonNode object, final Refs refs) {
        final ObjectNode copy = this.objectMapper.createObjectNode();
        object.properties().forEach(entry -> copy.set(entry.getKey(), this.withAddresses(entry.getValue(), refs)));
        return copy;
    }

    /** A copy of the list, each item with the addresses. */
    private JsonNode arrayWithAddresses(final JsonNode array, final Refs refs) {
        final ArrayNode copy = this.objectMapper.createArrayNode();
        array.forEach(item -> copy.add(this.withAddresses(item, refs)));
        return copy;
    }

    private String mediaKey(final UUID id, final Refs refs) {
        return "m" + (refs.usedImages.indexOf(id) + 1);
    }

    private String formKey(final UUID id, final Refs refs) {
        return "f" + (refs.usedForms.indexOf(id) + 1);
    }

    private String fileOf(final UUID id, final Refs refs) {
        final String mimeType = refs.images.get(id).mimeType();
        final String ending = TemplatePhotos.ending(mimeType).orElseThrow();
        return this.mediaKey(id, refs) + "." + ending;
    }

    private ArrayNode media(final Refs refs) {
        final ArrayNode media = this.objectMapper.createArrayNode();
        for (final UUID id : refs.usedImages) {
            final ObjectNode photo = media.addObject();
            photo.put(TemplateJson.KEY, this.mediaKey(id, refs));
            photo.put(TemplateJson.FILE, this.fileOf(id, refs));
            final Map<String, String> alt = refs.images.get(id).altTexts();
            photo.put(TemplateJson.ALT, alt == null ? "" : alt.getOrDefault(refs.language, ""));
        }
        return media;
    }

    /** The forms the pages show; who gets the answers is asked when the template is applied. */
    private ArrayNode forms(final Refs refs, final Map<UUID, String> pageKeys) {
        final ArrayNode forms = this.objectMapper.createArrayNode();
        for (final UUID id : refs.usedForms) {
            final FormDto form = refs.forms.get(id);
            final ObjectNode entry = forms.addObject();
            entry.put(TemplateJson.KEY, this.formKey(id, refs));
            entry.put(TemplateJson.NAME, form.name());
            final ObjectNode definition = form.definition().deepCopy();
            final UUID consent = TextRules.uuidOrNull(definition.path(FormJson.CONSENT_PAGE_ID).asText(null));
            definition.remove(FormJson.CONSENT_PAGE_ID);
            if (consent != null && pageKeys.containsKey(consent)) {
                entry.put(TemplateJson.CONSENT_PAGE, pageKeys.get(consent));
            }
            final ArrayNode links = this.pageLinksOf(definition, pageKeys, refs.language);
            if (!links.isEmpty()) {
                entry.set(TemplateJson.LINKS, links);
            }
            final JsonNode texts = this.onlyLanguage(definition, refs.language);
            entry.set(TemplateJson.DEFINITION, this.withAddresses(texts, refs));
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
            final UUID page = TextRules.uuidOrNull(field.path(FormJson.LINK_PAGE_ID).asText(null));
            final JsonNode label = field.path(FormJson.LINK_LABEL);
            field.remove(FormJson.LINK_PAGE_ID);
            field.remove(FormJson.LINK_LABEL);
            if (page != null && pageKeys.containsKey(page)) {
                final ObjectNode link = links.addObject().put(TemplateJson.FIELD, field.path(FormJson.ID).asText()).put(TemplateJson.PAGE, pageKeys.get(page));
                if (label.hasNonNull(language)) {
                    link.put(TemplateJson.LABEL, label.get(language).asText());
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
            object.fieldNames().forEachRemaining(keys::add);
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
            final String value = main.path(field.key()).asText(null);
            if (field != ContactField.NAME && value != null && !value.isBlank()) {
                basics.put(field.placeholder(), value.strip());
            }
        }
        return basics;
    }

    /** The basics back to their {@code [[…]]} — the longest first, so a name inside another stays whole. */
    private JsonNode withPlaceholders(final JsonNode template, final Map<String, String> basics) {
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
        } catch (final JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

}
