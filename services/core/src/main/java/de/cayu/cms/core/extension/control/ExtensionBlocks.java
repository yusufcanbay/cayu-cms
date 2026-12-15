package de.cayu.cms.core.extension.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.publish.control.FrameSettings;

/**
 * Blocks a program next to CaYu brings for the pages (e.g. products of a shop): CaYu knows none of them. A program names itself in
 * {@code cayu.extension-blocks} (environment {@code CAYU_EXTENSION_BLOCKS}, set by its own Docker Compose file): {@code Name|http://host:port/path/}
 * entries, several split by {@code ;} or a new line — an address inside the Docker network. Its secret lies in {@code <secrets>/extension-<name>}.
 * CaYu asks {@code <address>blocks} for the description (kept a minute) and {@code <address>render} for the HTML of one. Only while the frame for other
 * programs is on — switched off, there are no such blocks and nothing is asked.
 * <p>
 * Each block of an extension is a type of its own in the content of a page ({@code extension:shop:products}), its values stand in {@code data} like
 * those of CaYu's own blocks — so the editor needs nothing of its own for them.
 */
@ApplicationScoped
public class ExtensionBlocks {

    /** The type of a block of an extension: this, the name of the extension in small letters, ":" and the key of the block. */
    public static final String TYPE_PREFIX = "extension:";
    private static final String TYPE_SEPARATOR = ":";
    /** How long a description is kept before it is asked again (a new category shows within a minute). */
    static final Duration KEEP = Duration.ofMinutes(1);
    /** Between two entries, and between the name and the address of one. */
    private static final String ENTRIES = "[;\\n]";
    private static final String PARTS = "\\|";
    private static final int PART_COUNT = 2;
    /** Longest name of an extension or key of a block. */
    static final int NAME_MAX = 40;
    /** A name or key: small letters, digits and "-", 1 to NAME_MAX of them (✓ {@code shop}, {@code products}; ✗ {@code Shop!}, {@code ../x}, {@code a b}). */
    private static final Pattern ID = Pattern.compile("^[a-z0-9-]{1," + NAME_MAX + "}$");
    /** The kinds of fields an extension may use: values it can understand itself — no ids of CaYu's media, forms, pages or addresses. */
    static final Set<FieldKind> KINDS = Set.of(FieldKind.TEXT, FieldKind.MULTILINE, FieldKind.NUMBER, FieldKind.BOOLEAN, FieldKind.CHOICE,
            FieldKind.URL, FieldKind.LIST);

    @ConfigProperty(name = "cayu.extension-blocks")
    Optional<String> configured;

    /** Where the secrets of the extensions lie (Docker secrets). */
    @ConfigProperty(name = "cayu.extension-secrets", defaultValue = "/run/secrets")
    String secrets;

    @Inject
    FrameSettings frameSettings;

    @Inject
    ExtensionClient extensionClient;

    @Inject
    ObjectMapper objectMapper;

    /** An extension with blocks: its name as shown, its name in types and secrets, its address inside the Docker network. */
    public record Source(String name, String id, String address) {
    }

    /** One block of an extension: its type in the content, the extension, the key the extension knows it by, its name per language, its fields. */
    public record Block(String type, String extension, String key, Map<String, String> name, ComponentSchema schema) {
    }

    /** A block as the extension describes it. */
    record Described(String key, Map<String, String> name, Map<String, FieldSchema> fields) {
    }

    /** What an extension said last, and when. */
    private record Kept(Instant at, List<Block> blocks) {
    }

    private final Map<String, Kept> kept = new ConcurrentHashMap<>();

    /** The blocks of all extensions — none while the frame for other programs is off; an extension that does not answer brings none. */
    public Uni<List<Block>> blocks() {
        final Uni<Boolean> enabled = this.frameSettings.enabled();
        return enabled.flatMap(on -> {
            if (!on) {
                return Uni.createFrom().item(List.of());
            }
            final List<Uni<List<Block>>> asked = this.sources().stream().map(this::blocksOf).toList();
            if (asked.isEmpty()) {
                return Uni.createFrom().item(List.of());
            }
            return Uni.join().all(asked).andFailFast().map(lists -> lists.stream().flatMap(List::stream).toList());
        });
    }

    /** The schemas of the blocks of all extensions by their type — for checking what a page stores. */
    public Uni<Map<String, ComponentSchema>> schemas() {
        final Uni<List<Block>> all = this.blocks();
        return all.map(list -> {
            final Map<String, ComponentSchema> schemas = new LinkedHashMap<>();
            list.forEach(block -> schemas.put(block.type(), block.schema()));
            return schemas;
        });
    }

    /** The extension a block of this type belongs to — empty for a type that is none of an extension, or of one not configured. */
    public Optional<Source> sourceOf(final String type) {
        if (!type.startsWith(TYPE_PREFIX)) {
            return Optional.empty();
        }
        final String[] parts = type.substring(TYPE_PREFIX.length()).split(TYPE_SEPARATOR, -1);
        return this.sources().stream().filter(source -> parts.length == PART_COUNT && source.id().equals(parts[0])).findFirst();
    }

    /** The key of a block of an extension by its type ({@code extension:shop:products} → {@code products}). */
    public static String keyOf(final String type) {
        return type.substring(type.lastIndexOf(TYPE_SEPARATOR) + 1);
    }

    /** The secret shared with an extension — null if there is none (then CaYu asks it nothing, and accepts nothing from it). */
    public String secretOf(final Source source) {
        final Path file = Path.of(this.secrets, "extension-" + source.id());
        try {
            final String secret = Files.readString(file, StandardCharsets.UTF_8).strip();
            return secret.isEmpty() ? null : secret;
        } catch (final IOException exception) {
            Log.warnf("extension %s: no secret in %s", source.name(), file);
            return null;
        }
    }

    /** What the extensions said is forgotten: the next question asks them again (after "stale", in tests). */
    public void forget() {
        this.kept.clear();
    }

    /** The configured extensions with blocks. */
    public List<Source> sources() {
        return parse(this.configured.orElse(""));
    }

    private Uni<List<Block>> blocksOf(final Source source) {
        final Kept last = this.kept.get(source.id());
        if (last != null && last.at().plus(KEEP).isAfter(Instant.now())) {
            return Uni.createFrom().item(last.blocks());
        }
        final String secret = this.secretOf(source);
        if (secret == null) {
            return Uni.createFrom().item(List.of());
        }
        final Uni<String> answer = this.extensionClient.get(source.address() + "blocks", secret);
        return answer
                .map(text -> this.described(source, text))
                .invoke(blocks -> this.kept.put(source.id(), new Kept(Instant.now(), blocks)))
                .onFailure().recoverWithItem(failure -> {
                    Log.warnf("extension %s: no blocks (%s)", source.name(), failure.getMessage());
                    return List.of();
                });
    }

    /** The blocks of an answer; one that makes no sense is left out with a warning, the others stay. */
    List<Block> described(final Source source, final String text) {
        final List<Described> list;
        try {
            list = this.objectMapper.readValue(text, new TypeReference<>() {
            });
        } catch (final JacksonException exception) {
            throw new ExtensionClient.NoAnswer("description is no list of blocks");
        }
        final List<Block> blocks = new ArrayList<>();
        for (final Described described : list) {
            final String problem = problem(described);
            if (problem != null) {
                Log.warnf("extension %s: block %s left out — %s", source.name(), described.key(), problem);
                continue;
            }
            final String type = TYPE_PREFIX + source.id() + TYPE_SEPARATOR + described.key();
            blocks.add(new Block(type, source.name(), described.key(), described.name(), new ComponentSchema(type, false, null, described.fields(), null)));
        }
        return blocks;
    }

    /** Why a described block cannot be offered — null if it can. */
    static String problem(final Described described) {
        if (!id(described.key())) {
            return "key not like \"products\"";
        }
        if (described.name() == null || described.name().isEmpty() || described.fields() == null || described.fields().isEmpty()) {
            return "no name or no fields";
        }
        if (!kindsAllowed(described.fields())) {
            return "a field of a kind CaYu does not take from an extension";
        }
        if (!named(described.fields())) {
            return "a field without a label, or a choice without labels — CaYu has no names for the fields of an extension";
        }
        try {
            ComponentRegistry.check(TYPE_PREFIX + described.key(), described.fields());
        } catch (final IllegalStateException exception) {
            // the reason is the answer: the caller logs it with the block
            return exception.getMessage();
        }
        return null;
    }

    /** Every field has a name per language, every choice a label (the editor shows them; CaYu's texts know none of them). */
    private static boolean named(final Map<String, FieldSchema> fields) {
        return fields.values().stream().allMatch(field -> field.label() != null && !field.label().isEmpty() && labelledChoices(field)
                && (field.fields() == null || named(field.fields())));
    }

    private static boolean labelledChoices(final FieldSchema field) {
        return field.choices() == null || field.choices().stream().allMatch(choice -> choice.isObject() && choice.has(FieldSchema.CHOICE_LABEL));
    }

    private static boolean kindsAllowed(final Map<String, FieldSchema> fields) {
        return fields.values().stream().allMatch(field -> KINDS.contains(field.kind()) && (field.fields() == null || kindsAllowed(field.fields())));
    }

    /** The entries of {@code text}; one that is not "Name|http://…/" is left out, with a warning. */
    static List<Source> parse(final String text) {
        final List<Source> sources = new ArrayList<>();
        for (final String entry : text.split(ENTRIES)) {
            if (entry.isBlank()) {
                continue;
            }
            final String[] parts = entry.split(PARTS, -1);
            final String id = parts[0].strip().toLowerCase(Locale.ROOT);
            if (parts.length != PART_COUNT || !id(id) || !address(parts[1].strip())) {
                Log.warnf("extension with blocks left out, not \"Name|http://host:port/path/\": %s", entry.strip());
                continue;
            }
            sources.add(new Source(parts[0].strip(), id, parts[1].strip()));
        }
        return sources;
    }

    private static boolean id(final String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** An address the blocks are asked at: http(s), ends with "/" (✓ {@code http://shop:8095/shop/api/cayu/}; ✗ {@code /shop/}, {@code ftp://x/}). */
    private static boolean address(final String address) {
        return (address.startsWith("http://") || address.startsWith("https://")) && address.endsWith("/") && !address.contains(" ");
    }
}
