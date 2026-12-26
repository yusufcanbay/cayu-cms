package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.content.boundary.PageConstraints;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.boundary.TemplateSaveDto;
import de.cayu.cms.core.template.control.BuiltInTemplates;

/**
 * A website template as a ZIP — to take it from one CaYu to another: {@code site.json} and its photos side by side.
 * Passed on, an own template does not carry the details of the website it was made of: its example becomes a neutral
 * one. A ZIP that comes in is someone else's work and checked like everything typed and uploaded: only site.json and
 * pictures, limited in size and number; every photo made anew like an upload; texts, links, forms and design as when
 * they are saved. Blocking: call on a worker thread.
 */
@ApplicationScoped
public class TemplateArchive {

    /** The template itself — in a folder of templates and in the ZIP alike. */
    static final String SITE = "site.json";
    /** The ZIP is no template (wrong files, names or content); a file in it, or all of it, is too large. */
    public static final String BAD_ZIP = "siteTemplate.badZip";
    static final String TOO_LARGE = "siteTemplate.tooLarge";
    private static final String ZIP = ".zip";
    /**
     * Notes beside the files (sources of the photos …) — taken along, never read: letters, digits, "_" or "-", then
     * ".md" or ".txt". "QUELLEN.md" ✓, "fotos_quellen.txt" ✓, "../x.md" ✗, "notiz.pdf" ✗.
     */
    private static final Pattern NOTE = Pattern.compile("^[A-Za-z0-9_-]{1,40}\\.(md|txt)$");
    /** Key of a page, form or photo in the template: small letters, digits, "-". "kontakt" ✓, "Kontakt" ✗, "a b" ✗. */
    private static final Pattern KEY = Pattern.compile("^[a-z0-9-]{1,40}$");
    /** The address of a page, as typed in the editor (see PageConstraints.SLUG). */
    private static final Pattern SLUG = Pattern.compile(PageConstraints.SLUG);
    /** A name: 1 to 80 characters on one line, without [ ] < > (see TextRules.PLAIN_ONE_LINE). */
    private static final Pattern NAME = Pattern.compile("^[^\\r\\n\\[\\]<>]{1," + TemplateSaveDto.MAX_NAME + "}$");
    /** An example value for a placeholder: like NAME, but up to 200 characters and possibly empty. */
    private static final Pattern EXAMPLE = Pattern.compile("^[^\\r\\n\\[\\]<>]{0,200}$");
    /** Most entries in an uploaded ZIP — site.json, photos and notes; checked before anything is read. */
    static final int MAX_ENTRIES = 100;
    /** Longest file name of a downloaded template, from its name. */
    private static final int FILE_NAME_LENGTH = 80;
    private static final long MEGABYTE = 1024L * 1024;
    /** Largest site.json in a ZIP — pages, forms and texts, no pictures. */
    static final long MAX_SITE_BYTES = 5 * MEGABYTE;
    /** Largest ZIP unpacked, all entries together. */
    private static final long MAX_TOTAL_BYTES = 200 * MEGABYTE;
    private static final String LICENCES = "LIZENZEN.md";

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    TemplateContent templateContent;

    @Inject
    BuiltInTemplates builtInTemplates;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ObjectMapper objectMapper;

    /** The template as a ZIP in a temporary file (the caller sends and deletes it) and the name to download it as. */
    public record Archive(Path file, String fileName) {
    }

    /**
     * {@code name}/{@code description}: what the admin calls a built-in template (those have their names in the admin's
     * language files) — so it has them where it is uploaded.
     */
    public Archive write(final String key, final String name, final String description) {
        final JsonNode found = this.siteTemplates.find(key).orElseThrow(NotFoundException::new);
        final ObjectNode template = TemplateFormat.current(found);
        if (!template.hasNonNull(TemplateJson.NAME) && name != null && NAME.matcher(name.strip()).matches()) {
            template.put(TemplateJson.NAME, name.strip());
            template.put(TemplateJson.DESCRIPTION, description == null ? "" : description.strip());
        }
        if (this.siteTemplates.isOwn(key)) {
            final ObjectNode example = this.neutralExample(this.templateContent.language(template));
            template.set(TemplateJson.EXAMPLE, example);
            // its other addresses are those of the website too: each the neutral example (the keys stay, the blocks name them)
            for (final JsonNode address : template.path(TemplateJson.ADDRESSES)) {
                final ObjectNode entry = (ObjectNode) address;
                for (final ContactField field : ContactField.values()) {
                    entry.put(field.key(), example.path(field.placeholder()).asString());
                }
            }
            // the social media profiles are this website's own: they stay here
            template.remove(TemplateJson.SOCIAL);
        }
        try {
            final Path archive = Files.createTempFile("cayu-template-", ZIP);
            try (OutputStream out = Files.newOutputStream(archive); ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry(SITE));
                final byte[] site = this.objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(template);
                zip.write(site);
                zip.closeEntry();
                for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
                    final String file = photo.path(TemplateJson.FILE).asString();
                    final byte[] bytes = this.siteTemplates.bytes(key, file);
                    zip.putNextEntry(new ZipEntry(file));
                    zip.write(bytes);
                    zip.closeEntry();
                }
                final byte[] licences = this.licences(key);
                if (licences != null) {
                    zip.putNextEntry(new ZipEntry(LICENCES));
                    zip.write(licences);
                    zip.closeEntry();
                }
            }
            Log.infof("site template %s written as ZIP", key);
            return new Archive(archive, "cayu-vorlage-" + this.fileNameOf(key, template) + ZIP);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** An uploaded ZIP as a new own template; its key. */
    public String read(final Path upload) {
        final Map<String, byte[]> files = this.entries(upload);
        final byte[] site = files.remove(SITE);
        if (site == null) {
            throw ApiErrors.badRequest(BAD_ZIP);
        }
        final ObjectNode template;
        try {
            template = TemplateFormat.current(this.objectMapper.readTree(site));
        } catch (final TemplateFormat.UnknownFormatException exception) {
            throw ApiErrors.badRequest(exception.isNewer() ? "siteTemplate.newerFormat" : BAD_ZIP);
        } catch (final JacksonException exception) {
            throw ApiErrors.badRequest(BAD_ZIP);
        }
        final Map<String, byte[]> photos = this.photos(template, files);
        this.checked(template);
        template.put(TemplateJson.IMPORTED, Instant.now().toString());
        final String key = this.siteTemplates.save(template, photos);
        Log.infof("site template %s uploaded: %d pages, %d photos", key, template.path(TemplateJson.PAGES).size(), photos.size());
        return key;
    }

    /** The entries of the ZIP by name — only site.json, pictures and notes, nothing in folders, limited in size. */
    Map<String, byte[]> entries(final Path upload) {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(upload.toFile())) {
            if (zip.size() > MAX_ENTRIES) {
                throw ApiErrors.badRequest(TOO_LARGE);
            }
            final Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                final ZipEntry entry = entries.nextElement();
                final String name = entry.getName();
                if (entry.isDirectory() || NOTE.matcher(name).matches()) {
                    continue;
                }
                if (!SITE.equals(name) && !TemplatePhotos.isFileName(name)) {
                    throw ApiErrors.badRequest(BAD_ZIP);
                }
                final long limit = SITE.equals(name) ? MAX_SITE_BYTES : MediaProcessor.MAX_BYTES;
                // what the entry says about its size is not trusted: read at most one byte more than allowed
                try (InputStream in = zip.getInputStream(entry)) {
                    final byte[] bytes = in.readNBytes((int) limit + 1);
                    total += bytes.length;
                    if (bytes.length > limit || total > MAX_TOTAL_BYTES) {
                        throw ApiErrors.badRequest(TOO_LARGE);
                    }
                    files.put(name, bytes);
                }
            }
        } catch (final ZipException exception) {
            throw ApiErrors.badRequest(BAD_ZIP);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return files;
    }

    /** The photos the template names, each made anew like an upload (metadata gone, a real picture or refused). */
    private Map<String, byte[]> photos(final ObjectNode template, final Map<String, byte[]> files) {
        final Map<String, byte[]> photos = new LinkedHashMap<>();
        final Map<String, String> renamed = new HashMap<>();
        final ArrayNode media = this.objectMapper.createArrayNode();
        for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
            final String key = photo.path(TemplateJson.KEY).asString();
            final String file = photo.path(TemplateJson.FILE).asString();
            final byte[] bytes = files.get(file);
            if (!KEY.matcher(key).matches() || bytes == null) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            final MediaProcessor.Prepared prepared = MediaProcessor.prepare(bytes);
            if (!MediaKind.IMAGE.matches(prepared.mimeType())) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            final String name = key + "." + prepared.extension();
            photos.put(name, this.bytesOf(prepared));
            renamed.put(file, name);
            final ObjectNode entry = media.addObject();
            entry.put(TemplateJson.KEY, key);
            entry.put(TemplateJson.FILE, name);
            entry.put(TemplateJson.ALT, photo.path(TemplateJson.ALT).asString(""));
        }
        template.set(TemplateJson.MEDIA, media);
        final String tile = renamed.get(template.path(TemplateJson.PHOTO).asString(""));
        if (tile != null) {
            template.put(TemplateJson.PHOTO, tile);
        } else {
            template.remove(TemplateJson.PHOTO);
        }
        return photos;
    }

    /** Everything else as when it is typed in: name, pages and their blocks, forms, menus, design. */
    private void checked(final ObjectNode template) {
        this.checkTexts(template);
        final List<String> views = List.of(this.templateContent.language(template));
        final Map<String, String> ids = this.standIns(template, views);
        final JsonNode filled = this.templateContent.filledIn(template, this.templateContent.example(template));
        this.checkAddresses(filled);
        final Set<String> pageKeys = this.checkedPages(filled, ids, views);
        if (!pageKeys.contains(template.path(TemplateJson.HOME).asString())) {
            throw ApiErrors.badRequest(BAD_ZIP);
        }
        this.checkFormLinks(template, pageKeys);
        this.checkMenus(template, pageKeys);
        this.siteSettingsService.checkedDesign(this.templateContent.design(template.path(TemplateJson.DESIGN)));
    }

    /** Name, description, language and example — and that there are pages at all. */
    private void checkTexts(final ObjectNode template) {
        final String name = template.path(TemplateJson.NAME).asString("").strip();
        if (!NAME.matcher(name).matches() || template.path(TemplateJson.DESCRIPTION).asString("").length() > TemplateSaveDto.MAX_DESCRIPTION) {
            throw ApiErrors.badRequest(BAD_ZIP);
        }
        if (!template.path(TemplateJson.PAGES).isArray() || template.path(TemplateJson.PAGES).isEmpty()
                || !this.templateContent.language(template).matches(Languages.LANGUAGE_PATTERN)) {
            throw ApiErrors.badRequest(BAD_ZIP);
        }
        // the example goes into texts and the website's name when the template is opened to work on it
        for (final String value : this.templateContent.example(template).values()) {
            if (!EXAMPLE.matcher(value).matches()) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
        }
    }

    /** Photos, forms and addresses stand in as ids, as when the template is applied — the forms and the keys are checked on the way. */
    private Map<String, String> standIns(final ObjectNode template, final List<String> views) {
        final Map<String, String> ids = new HashMap<>();
        for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
            final String key = photo.path(TemplateJson.KEY).asString();
            ids.put(TemplateJson.MEDIA_REF + key, this.idOf(key));
        }
        for (final JsonNode form : template.path(TemplateJson.FORMS)) {
            final String key = form.path(TemplateJson.KEY).asString();
            if (!KEY.matcher(key).matches() || !NAME.matcher(form.path(TemplateJson.NAME).asString()).matches()) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            ids.put(TemplateJson.FORM_REF + key, this.idOf(key));
            FormDefinition.validate(form.path(TemplateJson.DEFINITION), views);
        }
        for (final JsonNode address : template.path(TemplateJson.ADDRESSES)) {
            final String key = address.path(TemplateJson.KEY).asString();
            if (!address.isObject() || !KEY.matcher(key).matches()) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            ids.put(TemplateJson.ADDRESS_REF + key, this.idOf(key));
        }
        return ids;
    }

    /** The addresses with the example in their [[…]]: each value like one of the example. */
    private void checkAddresses(final JsonNode filled) {
        for (final JsonNode address : filled.path(TemplateJson.ADDRESSES)) {
            for (final ContactField field : ContactField.values()) {
                final String value = address.path(field.key()).asString("");
                if (!value.contains("[[") && !EXAMPLE.matcher(value).matches()) {
                    throw ApiErrors.badRequest(BAD_ZIP);
                }
            }
        }
    }

    /** The pages and their blocks; the keys of the pages. */
    private Set<String> checkedPages(final JsonNode filled, final Map<String, String> ids, final List<String> views) {
        final Set<String> keys = new HashSet<>();
        for (final JsonNode page : filled.path(TemplateJson.PAGES)) {
            final String key = page.path(TemplateJson.KEY).asString();
            if (!KEY.matcher(key).matches() || !keys.add(key) || !SLUG.matcher(page.path(TemplateJson.SLUG).asString()).matches()
                    || page.path(TemplateJson.TITLE).asString("").isBlank()) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            if (!TemplateContent.hasKnownPageType(page)) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            // only the page templates that come with CaYu: an own one of another website is not here
            if (page.hasNonNull(TemplateJson.TEMPLATE) && this.builtInTemplates.find(page.path(TemplateJson.TEMPLATE).asString()).isEmpty()) {
                throw ApiErrors.badRequest(BAD_ZIP);
            }
            for (final JsonNode block : page.path(BlockJson.BLOCKS)) {
                this.checkedBlock(block, ids, views);
            }
        }
        return keys;
    }

    /** The page a checkbox links: a page of this template, on a checkbox of that form. */
    private void checkFormLinks(final ObjectNode template, final Set<String> pageKeys) {
        for (final JsonNode form : template.path(TemplateJson.FORMS)) {
            for (final JsonNode link : form.path(TemplateJson.LINKS)) {
                final ObjectNode field = FormDefinition.field(form.path(TemplateJson.DEFINITION), link.path(TemplateJson.FIELD).asString());
                final String label = link.path(TemplateJson.LABEL).asString("");
                if (field == null || !FormJson.TYPE_CHECKBOX.equals(field.path(FormJson.TYPE).asString()) || !pageKeys.contains(link.path(TemplateJson.PAGE).asString())
                        || !label.isEmpty() && !NAME.matcher(label).matches()) {
                    throw ApiErrors.badRequest(BAD_ZIP);
                }
            }
        }
    }

    /** Every entry of a menu has a label that fits, a level there is, and leads to a page of this template or a safe address. */
    private void checkMenus(final ObjectNode template, final Set<String> pageKeys) {
        for (final Menu menu : Menu.values()) {
            for (final JsonNode entry : template.path(TemplateJson.MENUS).path(menu.name())) {
                final boolean page = pageKeys.contains(entry.path(TemplateJson.PAGE).asString(""));
                final String url = entry.path(TemplateJson.URL).asString(null);
                final String label = entry.path(TemplateJson.LABEL).asString("");
                if (label.isBlank() || label.length() > MenuItemDto.MAX_LABEL || !page && !Urls.isSafe(url)) {
                    throw ApiErrors.badRequest(BAD_ZIP);
                }
                final int level = entry.path(TemplateJson.LEVEL).asInt(0);
                if (level < 0 || level > MenuItemDto.DEEPEST) {
                    throw ApiErrors.badRequest(BAD_ZIP);
                }
            }
        }
    }

    private void checkedBlock(final JsonNode given, final Map<String, String> ids, final List<String> views) {
        final ComponentSchema schema = this.componentRegistry.find(given.path(BlockJson.TYPE).asString())
                .orElseThrow(() -> ApiErrors.badRequest(BAD_ZIP));
        final JsonNode block = this.templateContent.resolved(given.deepCopy(), ids);
        this.templateContent.withoutTypedPlaceholders(block);
        // how a mistake names the block; one without an id is just "block"
        final String blockId = block.path(BlockJson.ID).asString("block");
        this.componentValidator.validateData(blockId, schema, block.path(BlockJson.DATA), views);
        if (block.has(BlockJson.OPTIONS)) {
            this.componentValidator.validateOptions(blockId, schema, block.path(BlockJson.OPTIONS), views);
        }
    }

    /** A stand-in id for a photo or form of the template — only to check the blocks that name it. */
    private String idOf(final String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private ObjectNode neutralExample(final String language) {
        final SiteMessages texts = SiteTexts.messages(language);
        final ObjectNode example = this.objectMapper.createObjectNode();
        for (final ContactField field : ContactField.values()) {
            example.put(field.placeholder(), exampleOf(texts, field));
        }
        return example;
    }

    /** The made-up example of a field in the language, e.g. "Musterstraße 1". */
    private static String exampleOf(final SiteMessages texts, final ContactField field) {
        return switch (field) {
            case NAME -> texts.exampleName();
            case STREET -> texts.exampleStreet();
            case POSTAL_CODE -> texts.examplePostalCode();
            case CITY -> texts.exampleCity();
            case PHONE -> texts.examplePhone();
            case EMAIL -> texts.exampleEmail();
        };
    }

    /** Where the photos of the built-in templates come from — they go along with them. */
    private byte[] licences(final String key) {
        if (this.siteTemplates.isOwn(key)) {
            return null;
        }
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(SiteTemplates.DIRECTORY + LICENCES)) {
            return in == null ? null : in.readAllBytes();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private byte[] bytesOf(final MediaProcessor.Prepared prepared) {
        if (prepared.file() == null) {
            return prepared.original();
        }
        try {
            return Files.readAllBytes(prepared.file());
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        } finally {
            try {
                Files.deleteIfExists(prepared.file());
            } catch (final IOException exception) {
                Log.warnf("temporary file %s not deleted", prepared.file());
            }
        }
    }

    /** A file name from the template's name ({@code praxis-modern}), else its key. */
    private String fileNameOf(final String key, final JsonNode template) {
        final String name = TextRules.slug(template.path(TemplateJson.NAME).asString(key), FILE_NAME_LENGTH);
        return name.isEmpty() ? key : name;
    }
}
