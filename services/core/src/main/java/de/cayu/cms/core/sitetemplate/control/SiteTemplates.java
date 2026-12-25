package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import com.github.f4b6a3.uuid.UuidCreator;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.runtime.Startup;

import de.cayu.cms.core.common.Resources;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.media.control.MediaConfig;

/**
 * Whole websites to start from (a practice, a craft business, a club …): {@code site-templates/index.json} + per template
 * {@code site-templates/<key>/site.json} with pages, menu, forms, design and the photos beside it. Texts in German with
 * {@code [[…]]} where something of one's own belongs. Names and descriptions live in the admin's language files. A
 * template with an unknown component or a missing photo stops the start.
 * <p>
 * Own templates — a website saved as a template — live in the same format beside the media
 * ({@code <media>/site-templates/<id>/}), so a backup has them too; they bring their name and description along.
 * Every template is read in the format of now ({@link TemplateFormat}).
 */
@Startup
@ApplicationScoped
public class SiteTemplates {

    static final String DIRECTORY = "site-templates/";

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    MediaConfig mediaConfig;

    @Inject
    ObjectMapper objectMapper;

    /** A template being replaced lies beside the others: ".<key>-new" the one to come, ".<key>-old" the one before — hidden, never listed. */
    private static final String HIDDEN = ".";
    private static final String NEW = "-new";
    private static final String OLD = "-old";

    private final Map<String, JsonNode> builtIn = new LinkedHashMap<>();

    @PostConstruct
    void load() {
        bringBackLeftOver(this.ownDirectory());
        final List<String> keys = Resources.readIndex(this.objectMapper, DIRECTORY);
        for (final String key : keys) {
            final ObjectNode read = Resources.readJson(this.objectMapper, DIRECTORY + key + "/" + TemplateArchive.SITE, new TypeReference<>() {
            });
            // their blocks always fit the components of now (ComponentCompatibilityTest) — no step may change them again
            read.put(TemplateJson.CONTENT_VERSION, ContentSteps.VERSION);
            final JsonNode template = TemplateFormat.current(read);
            this.check(key, template);
            for (final JsonNode photo : template.path(TemplateJson.MEDIA)) {
                this.bytes(key, photo.path(TemplateJson.FILE).asString());
            }
            this.builtIn.put(key, template);
        }
        Log.infof("%d site templates loaded: %s", this.builtIn.size(), this.builtIn.keySet());
    }

    /** The built-in templates of the collection (not the hidden demo), then the own ones (newest first). */
    public Map<String, JsonNode> all() {
        final Map<String, JsonNode> all = new LinkedHashMap<>();
        this.builtIn.forEach((key, template) -> {
            if (!template.path(TemplateJson.HIDDEN).asBoolean(false)) {
                all.put(key, template);
            }
        });
        for (final String key : this.ownKeys()) {
            this.own(key).ifPresent(template -> all.put(key, template));
        }
        return all;
    }

    public Optional<JsonNode> find(final String key) {
        if (this.builtIn.containsKey(key)) {
            return Optional.of(this.builtIn.get(key));
        }
        return this.own(key);
    }

    /** A website saved as a template — not one of those that come with CaYu. */
    public boolean isOwn(final String key) {
        // own templates are kept under an id, the built-in ones under a name ("schule")
        return TextRules.isUuid(key);
    }

    /** A photo of a template (only names from its site.json — never a path from outside). */
    public byte[] bytes(final String key, final String file) {
        if (!TemplatePhotos.isMediaFileName(file)) {
            throw new IllegalStateException("site template " + key + ": bad file name " + file);
        }
        if (this.isOwn(key)) {
            try {
                return Files.readAllBytes(this.ownDirectory().resolve(key).resolve(file));
            } catch (final IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(DIRECTORY + key + "/" + file)) {
            if (in == null) {
                throw new IllegalStateException("site template " + key + ": missing " + file);
            }
            return in.readAllBytes();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Keeps a website as an own template: written beside, then moved in place — a half written template is never
     * listed. Blocking: call on a worker thread.
     */
    public String save(final JsonNode template, final Map<String, byte[]> photos) {
        final String key = UuidCreator.getTimeOrderedEpoch().toString();
        final Path written = this.written(key, template, photos);
        try {
            Files.move(written, this.ownDirectory().resolve(key), StandardCopyOption.ATOMIC_MOVE);
        } catch (final IOException exception) {
            this.deleteDirectory(written);
            throw new UncheckedIOException(exception);
        }
        return key;
    }

    /**
     * Brings an own template up to date — the new one written beside first, then swapped with the old one, so the
     * template is always whole. Blocking: call on a worker thread.
     */
    public void replace(final String key, final JsonNode template, final Map<String, byte[]> photos) {
        if (!this.isOwn(key)) {
            throw new IllegalArgumentException("not an own template: " + key);
        }
        final Path written = this.written(key, template, photos);
        final Path current = this.ownDirectory().resolve(key);
        final Path old = this.ownDirectory().resolve(HIDDEN + key + OLD);
        try {
            this.deleteDirectory(old);
            swap(written, current, old);
        } catch (final IOException exception) {
            this.deleteDirectory(written);
            throw new UncheckedIOException(exception);
        }
        this.deleteDirectory(old);
    }

    /** The new template in the place of the one of now, which is kept as {@code old} — and comes back if the new one cannot take its place. */
    static void swap(final Path written, final Path current, final Path old) throws IOException {
        Files.move(current, old, StandardCopyOption.ATOMIC_MOVE);
        try {
            Files.move(written, current, StandardCopyOption.ATOMIC_MOVE);
        } catch (final IOException exception) {
            Files.move(old, current, StandardCopyOption.ATOMIC_MOVE);
            throw exception;
        }
    }

    /** The server stopped while a template was replaced: the one before is only there hidden — it gets its place back. */
    static void bringBackLeftOver(final Path directory) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (Stream<Path> entries = Files.list(directory)) {
            for (final Path old : entries.filter(SiteTemplates::isLeftOver).toList()) {
                final String key = keyOfOld(old);
                final Path current = directory.resolve(key);
                if (!Files.exists(current)) {
                    Files.move(old, current, StandardCopyOption.ATOMIC_MOVE);
                    Log.warnf("own site template %s was left hidden while being replaced, brought back", key);
                }
            }
        } catch (final IOException exception) {
            // the website and the other templates do not need it: no reason not to start
            Log.warnf(exception, "own site templates left hidden could not be brought back");
        }
    }

    private static boolean isLeftOver(final Path entry) {
        final String name = entry.getFileName().toString();
        return name.startsWith(HIDDEN) && name.endsWith(OLD) && TextRules.isUuid(keyOfOld(entry));
    }

    /** ".<key>-old" → the key. */
    private static String keyOfOld(final Path old) {
        final String name = old.getFileName().toString();
        return name.substring(HIDDEN.length(), name.length() - OLD.length());
    }

    /** The template and its photos in a hidden directory beside the others. */
    private Path written(final String key, final JsonNode template, final Map<String, byte[]> photos) {
        final Path temporary = this.ownDirectory().resolve(HIDDEN + key + NEW);
        try {
            this.deleteDirectory(temporary);
            Files.createDirectories(temporary);
            for (final Map.Entry<String, byte[]> photo : photos.entrySet()) {
                if (!TemplatePhotos.isFileName(photo.getKey())) {
                    throw new IllegalStateException("bad file name " + photo.getKey());
                }
                Files.write(temporary.resolve(photo.getKey()), photo.getValue());
            }
            this.objectMapper.writerWithDefaultPrettyPrinter().writeValue(temporary.resolve(TemplateArchive.SITE).toFile(), template);
            return temporary;
        } catch (final IOException exception) {
            this.deleteDirectory(temporary);
            throw new UncheckedIOException(exception);
        } catch (final RuntimeException exception) {
            this.deleteDirectory(temporary);
            throw exception;
        }
    }

    /** Removes an own template; false if there is none of that key. Blocking: call on a worker thread. */
    public boolean delete(final String key) {
        if (!this.isOwn(key) || !Files.isDirectory(this.ownDirectory().resolve(key))) {
            return false;
        }
        this.deleteDirectory(this.ownDirectory().resolve(key));
        return true;
    }

    private Optional<JsonNode> own(final String key) {
        if (!this.isOwn(key)) {
            return Optional.empty();
        }
        final Path site = this.ownDirectory().resolve(key).resolve(TemplateArchive.SITE);
        if (!Files.isRegularFile(site)) {
            return Optional.empty();
        }
        try {
            // older ones are brought to the format of now; one of a newer CaYu is left out
            final JsonNode template = TemplateFormat.current(this.objectMapper.readTree(site.toFile()));
            this.check(key, template);
            return Optional.of(template);
        } catch (final JacksonException | IllegalStateException exception) {
            Log.warnf("own site template %s left out: %s", key, exception.getMessage());
            return Optional.empty();
        }
    }

    /** Newest first — the keys are time-ordered. */
    private List<String> ownKeys() {
        final Path directory = this.ownDirectory();
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(directory)) {
            final List<String> keys = new ArrayList<>(entries.map(entry -> entry.getFileName().toString())
                    .filter(TextRules::isUuid).toList());
            keys.sort(Comparator.reverseOrder());
            return keys;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Every block of a known component — else the template is not read. */
    private void check(final String key, final JsonNode template) {
        for (final JsonNode page : template.path(TemplateJson.PAGES)) {
            for (final JsonNode block : page.path(BlockJson.BLOCKS)) {
                if (this.componentRegistry.find(block.path(BlockJson.TYPE).asString()).isEmpty()) {
                    throw new IllegalStateException("site template " + key + ": unknown component " + block.path(BlockJson.TYPE));
                }
            }
        }
    }

    private Path ownDirectory() {
        return this.mediaConfig.dir().toAbsolutePath().resolve(DIRECTORY);
    }

    private void deleteDirectory(final Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> files = Files.walk(directory)) {
            for (final Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
