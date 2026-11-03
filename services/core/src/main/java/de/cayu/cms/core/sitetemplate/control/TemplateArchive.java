package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.content.boundary.PageConstraints;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.media.control.MediaProcessor;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteMessages;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * A website template as a ZIP — to take it from one CaYu to another: {@code site.json} and its photos side by side.
 * Passed on, an own template does not carry the details of the website it was made of: its example becomes a neutral
 * one. A ZIP that comes in is someone else's work and checked like everything typed and uploaded: only site.json and
 * pictures, limited in size and number; every photo made anew like an upload; texts, links, forms and design as when
 * they are saved. Blocking: call on a worker thread.
 */
@ApplicationScoped
public class TemplateArchive {

    static final String SITE = "site.json";
    /**
     * Notes beside the files (sources of the photos …) — taken along, never read: letters, digits, "_" or "-", then
     * ".md" or ".txt". "QUELLEN.md" ✓, "fotos_quellen.txt" ✓, "../x.md" ✗, "notiz.pdf" ✗.
     */
    private static final Pattern NOTE = Pattern.compile("^[A-Za-z0-9_-]{1,40}\\.(md|txt)$");
    /** A photo of the template: small letters, digits, "-", then a picture ending. "hero.jpg" ✓, "Hero.JPG" ✗, "a/b.png" ✗. */
    private static final Pattern PHOTO = Pattern.compile("^[a-z0-9-]{1,60}\\.(jpg|jpeg|png|webp)$");
    /** Key of a page, form or photo in the template: small letters, digits, "-". "kontakt" ✓, "Kontakt" ✗, "a b" ✗. */
    private static final Pattern KEY = Pattern.compile("^[a-z0-9-]{1,40}$");
    /** The address of a page, as typed in the editor (see PageConstraints.SLUG). */
    private static final Pattern SLUG = Pattern.compile(PageConstraints.SLUG);
    /** A name: 1 to 80 characters on one line, without [ ] < > (see TextRules.PLAIN_ONE_LINE). */
    private static final Pattern NAME = Pattern.compile("^[^\\r\\n\\[\\]<>]{1,80}$");
    /** An example value for a placeholder: like NAME, but up to 200 characters and possibly empty. */
    private static final Pattern EXAMPLE = Pattern.compile("^[^\\r\\n\\[\\]<>]{0,200}$");
    /** A page template that comes with CaYu: 1 to 30 small letters. "kontakt" ✓, "mein-template" ✗. */
    private static final Pattern BUILT_IN_PAGE_TEMPLATE = Pattern.compile("^[a-z]{1,30}$");
    private static final int MAX_ENTRIES = 100;
    private static final int FILE_NAME_LENGTH = 80;
    private static final long MAX_SITE_BYTES = 5L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 200L * 1024 * 1024;
    private static final String LICENCES = "LIZENZEN.md";

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    TemplateContent templateContent;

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
        if (!template.hasNonNull("name") && name != null && NAME.matcher(name.strip()).matches()) {
            template.put("name", name.strip());
            template.put("description", description == null ? "" : description.strip());
        }
        if (this.siteTemplates.isOwn(key)) {
            template.set("example", this.neutralExample(this.templateContent.language(template)));
        }
        try {
            final Path archive = Files.createTempFile("cayu-template-", ".zip");
            try (OutputStream out = Files.newOutputStream(archive); ZipOutputStream zip = new ZipOutputStream(out)) {
                zip.putNextEntry(new ZipEntry(SITE));
                final byte[] site = this.objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(template);
                zip.write(site);
                zip.closeEntry();
                for (final JsonNode photo : template.path("media")) {
                    final String file = photo.path("file").asText();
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
            return new Archive(archive, "cayu-vorlage-" + this.fileNameOf(key, template) + ".zip");
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** An uploaded ZIP as a new own template; its key. */
    public String read(final Path upload) {
        final Map<String, byte[]> files = this.entries(upload);
        final byte[] site = files.remove(SITE);
        if (site == null) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        final ObjectNode template;
        try {
            template = TemplateFormat.current(this.objectMapper.readTree(site));
        } catch (final TemplateFormat.UnknownFormatException exception) {
            throw ApiErrors.badRequest(exception.isNewer() ? "siteTemplate.newerFormat" : "siteTemplate.badZip");
        } catch (final IOException exception) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        final Map<String, byte[]> photos = this.photos(template, files);
        this.checked(template);
        template.put("imported", Instant.now().toString());
        final String key = this.siteTemplates.save(template, photos);
        Log.infof("site template %s uploaded: %d pages, %d photos", key, template.path("pages").size(), photos.size());
        return key;
    }

    /** The entries of the ZIP by name — only site.json, pictures and notes, nothing in folders, limited in size. */
    private Map<String, byte[]> entries(final Path upload) {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(upload.toFile())) {
            if (zip.size() > MAX_ENTRIES) {
                throw ApiErrors.badRequest("siteTemplate.tooLarge");
            }
            final Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                final ZipEntry entry = entries.nextElement();
                final String name = entry.getName();
                if (entry.isDirectory() || NOTE.matcher(name).matches()) {
                    continue;
                }
                if (!SITE.equals(name) && !PHOTO.matcher(name).matches()) {
                    throw ApiErrors.badRequest("siteTemplate.badZip");
                }
                final long limit = SITE.equals(name) ? MAX_SITE_BYTES : MediaProcessor.MAX_BYTES;
                // what the entry says about its size is not trusted: read at most one byte more than allowed
                try (InputStream in = zip.getInputStream(entry)) {
                    final byte[] bytes = in.readNBytes((int) limit + 1);
                    total += bytes.length;
                    if (bytes.length > limit || total > MAX_TOTAL_BYTES) {
                        throw ApiErrors.badRequest("siteTemplate.tooLarge");
                    }
                    files.put(name, bytes);
                }
            }
        } catch (final ZipException exception) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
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
        for (final JsonNode photo : template.path("media")) {
            final String key = photo.path("key").asText();
            final String file = photo.path("file").asText();
            final byte[] bytes = files.get(file);
            if (!KEY.matcher(key).matches() || bytes == null) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
            final MediaProcessor.Prepared prepared = MediaProcessor.prepare(bytes);
            if (!prepared.mimeType().startsWith("image/")) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
            final String name = key + "." + prepared.extension();
            photos.put(name, this.bytesOf(prepared));
            renamed.put(file, name);
            final ObjectNode entry = media.addObject();
            entry.put("key", key);
            entry.put("file", name);
            entry.put("alt", photo.path("alt").asText(""));
        }
        template.set("media", media);
        final String tile = renamed.get(template.path("photo").asText(""));
        if (tile != null) {
            template.put("photo", tile);
        } else {
            template.remove("photo");
        }
        return photos;
    }

    /** Everything else as when it is typed in: name, pages and their blocks, forms, menus, design. */
    private void checked(final ObjectNode template) {
        final String name = template.path("name").asText("").strip();
        if (!NAME.matcher(name).matches() || template.path("description").asText("").length() > 300) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        if (!template.path("pages").isArray() || template.path("pages").isEmpty()
                || !this.templateContent.language(template).matches(Languages.LANGUAGE_PATTERN)) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        // the example goes into texts and the website's name when the template is opened to work on it
        for (final Map.Entry<String, String> value : this.templateContent.example(template).entrySet()) {
            if (!EXAMPLE.matcher(value.getValue()).matches()) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
        }
        final String language = this.templateContent.language(template);
        final List<String> views = List.of(language);
        // photos and forms stand in as ids, as when the template is applied
        final Map<String, String> ids = new HashMap<>();
        template.path("media").forEach(photo -> ids.put("$media:" + photo.path("key").asText(), this.idOf(photo.path("key").asText())));
        for (final JsonNode form : template.path("forms")) {
            if (!KEY.matcher(form.path("key").asText()).matches() || !NAME.matcher(form.path("name").asText()).matches()) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
            ids.put("$form:" + form.path("key").asText(), this.idOf(form.path("key").asText()));
            FormDefinition.validate(form.path("definition"), views);
        }
        final JsonNode filled = this.templateContent.filledIn(template, this.templateContent.example(template));
        final Set<String> keys = new HashSet<>();
        for (final JsonNode page : filled.path("pages")) {
            final String key = page.path("key").asText();
            if (!KEY.matcher(key).matches() || !keys.add(key) || !SLUG.matcher(page.path("slug").asText()).matches()
                    || page.path("title").asText("").isBlank()) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
            if (page.hasNonNull("template") && !BUILT_IN_PAGE_TEMPLATE.matcher(page.path("template").asText()).matches()) {
                throw ApiErrors.badRequest("siteTemplate.badZip");
            }
            for (final JsonNode block : page.path("blocks")) {
                this.checkedBlock(block, ids, views);
            }
        }
        if (!keys.contains(template.path("home").asText())) {
            throw ApiErrors.badRequest("siteTemplate.badZip");
        }
        // the page a checkbox links: a page of this template, on a checkbox of that form
        for (final JsonNode form : template.path("forms")) {
            for (final JsonNode link : form.path("links")) {
                final ObjectNode field = TemplateContent.formField(form.path("definition"), link.path("field").asText());
                final String label = link.path("label").asText("");
                if (field == null || !"checkbox".equals(field.path("type").asText()) || !keys.contains(link.path("page").asText())
                        || !label.isEmpty() && !NAME.matcher(label).matches()) {
                    throw ApiErrors.badRequest("siteTemplate.badZip");
                }
            }
        }
        for (final Menu menu : Menu.values()) {
            for (final JsonNode entry : template.path("menus").path(menu.name())) {
                final boolean page = keys.contains(entry.path("page").asText(""));
                final String url = entry.path("url").asText(null);
                if (entry.path("label").asText("").isBlank() || !page && !Urls.isSafe(url)) {
                    throw ApiErrors.badRequest("siteTemplate.badZip");
                }
            }
        }
        this.siteSettingsService.checkedDesign(this.templateContent.design(template.path("design")));
    }

    private void checkedBlock(final JsonNode given, final Map<String, String> ids, final List<String> views) {
        final ComponentSchema schema = this.componentRegistry.find(given.path("type").asText())
                .orElseThrow(() -> ApiErrors.badRequest("siteTemplate.badZip"));
        final JsonNode block = this.templateContent.resolved(given.deepCopy(), ids);
        this.templateContent.withoutTypedPlaceholders(block);
        final String blockId = block.path("id").asText("block");
        this.componentValidator.validateData(blockId, schema, block.path("data"), views);
        if (block.has("options")) {
            this.componentValidator.validateOptions(blockId, schema, block.path("options"), views);
        }
    }

    /** A stand-in id for a photo or form of the template — only to check the blocks that name it. */
    private String idOf(final String key) {
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private ObjectNode neutralExample(final String language) {
        final SiteMessages texts = SiteTexts.messages(language);
        final List<String> values = List.of(texts.exampleName(), texts.exampleStreet(), texts.examplePostalCode(),
                texts.exampleCity(), texts.examplePhone(), texts.exampleEmail());
        final ObjectNode example = this.objectMapper.createObjectNode();
        for (int index = 0; index < TemplateContent.BASICS.size(); index++) {
            example.put(TemplateContent.BASICS.get(index), values.get(index));
        }
        return example;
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
        final String name = TextRules.slug(template.path("name").asText(key), FILE_NAME_LENGTH);
        return name.isEmpty() ? key : name;
    }
}
