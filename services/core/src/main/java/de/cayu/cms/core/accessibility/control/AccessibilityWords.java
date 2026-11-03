package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.accessibility.boundary.LanguageWordsDto;
import de.cayu.cms.core.accessibility.boundary.WordListDto;
import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The words the accessibility check looks for, per language: CaYu's own lists (files in {@code accessibility-words/},
 * they come with every update) plus what a website adds or does not want to hear about (in the database, setting
 * {@value #KEY}: {@code {"de": {"vagueLinks": {"add": [...], "ignore": [...]}, "emptyAlts": {...}}}}).
 */
@ApplicationScoped
public class AccessibilityWords {

    static final String KEY = "accessibilityWords";
    private static final String DIRECTORY = "/accessibility-words/";
    /** Words of every language ("img"). */
    /** What the audit log names as the changed thing. */
    private static final String AUDIT_TYPE = "AccessibilityWords";
    private static final String ALL = "all";
    private static final String ADD = "add";
    private static final String IGNORE = "ignore";

    /** The words a check of one view uses. */
    public record Words(Set<String> vagueLinks, Set<String> emptyAlts) {

        public static final Words NONE = new Words(Set.of(), Set.of());

        public Set<String> of(final WordKind kind) {
            return kind == WordKind.VAGUE_LINKS ? this.vagueLinks : this.emptyAlts;
        }
    }

    private final Map<String, Map<WordKind, List<String>>> defaults = new ConcurrentHashMap<>();

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** The words for checking pages in these views (one entry per view). */
    @WithSession
    public Uni<Map<String, Words>> forViews(final List<String> views) {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(found -> {
            final JsonNode own = found == null ? this.objectMapper.createObjectNode() : found.getValue();
            final Map<String, Words> words = new LinkedHashMap<>();
            for (final String view : views) {
                final String language = Languages.base(view);
                words.put(view, new Words(this.effective(language, WordKind.VAGUE_LINKS, own),
                        this.effective(language, WordKind.EMPTY_ALTS, own)));
            }
            return words;
        });
    }

    /** For the admin: every language of the website with CaYu's words and its own. */
    @WithSession
    public Uni<List<LanguageWordsDto>> forSite() {
        final Uni<List<String>> languages = this.siteSettingsService.languages().map(found -> found.languages());
        return languages.flatMap(list -> this.siteSettingRepository.findById(KEY).map(found -> {
            final JsonNode own = found == null ? this.objectMapper.createObjectNode() : found.getValue();
            return list.stream().map(language -> this.toDto(language, own)).toList();
        }));
    }

    /** Saves what the website adds and ignores in one language. */
    @WithTransaction
    public Uni<LanguageWordsDto> save(final LanguageWordsDto given) {
        final String language = given.language();
        return this.requireLanguage(language)
                .flatMap(_ -> this.update(own -> {
                    final ObjectNode lists = own.putObject(language);
                    lists.set(WordKind.VAGUE_LINKS.key(), this.listsJson(WordKind.VAGUE_LINKS, given.vagueLinks()));
                    lists.set(WordKind.EMPTY_ALTS.key(), this.listsJson(WordKind.EMPTY_ALTS, given.emptyAlts()));
                }))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, language, language))
                .invoke(_ -> Log.infof("accessibility words of language %s saved", language))
                .map(own -> this.toDto(language, own));
    }

    /** "Not on this website": the word is not reported any more in this language. */
    @WithTransaction
    public Uni<LanguageWordsDto> ignore(final String language, final WordKind kind, final String word) {
        final String normalized = kind.normalize(word);
        return this.requireLanguage(language)
                .flatMap(_ -> this.update(own -> {
                    final ObjectNode lists = own.has(language) ? (ObjectNode) own.get(language) : own.putObject(language);
                    final ObjectNode list = lists.has(kind.key()) ? (ObjectNode) lists.get(kind.key()) : lists.putObject(kind.key());
                    final Set<String> ignored = this.words(list.path(IGNORE));
                    ignored.add(normalized);
                    list.set(ADD, list.has(ADD) ? list.get(ADD) : this.objectMapper.createArrayNode());
                    list.set(IGNORE, this.array(ignored));
                }))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AUDIT_TYPE, language, language))
                .invoke(_ -> Log.infof("accessibility word ignored in language %s (%s)", language, kind.key()))
                .map(own -> this.toDto(language, own));
    }

    private Uni<Void> requireLanguage(final String language) {
        return this.siteSettingsService.languages().invoke(languages -> {
            if (!languages.languages().contains(language)) {
                throw ApiErrors.badRequest("accessibility.wordsLanguage");
            }
        }).replaceWithVoid();
    }

    /** Changes the setting (made if there is none yet) and gives it back. */
    private Uni<ObjectNode> update(final Consumer<ObjectNode> change) {
        return this.siteSettingRepository.findById(KEY).flatMap(found -> {
            final ObjectNode own = found == null ? this.objectMapper.createObjectNode() : found.getValue().deepCopy();
            change.accept(own);
            if (found != null) {
                found.setValue(own);
                return Uni.createFrom().item(own);
            }
            final SiteSetting first = new SiteSetting();
            first.setKey(KEY);
            first.setValue(own);
            return this.siteSettingRepository.persist(first).replaceWith(own);
        });
    }

    /** CaYu's words plus the website's, minus those it ignores. */
    private Set<String> effective(final String language, final WordKind kind, final JsonNode own) {
        final JsonNode lists = own.path(language).path(kind.key());
        final Set<String> words = new LinkedHashSet<>(this.defaults(ALL, kind));
        words.addAll(this.defaults(language, kind));
        words.addAll(this.words(lists.path(ADD)));
        words.removeAll(this.words(lists.path(IGNORE)));
        return Set.copyOf(words);
    }

    private LanguageWordsDto toDto(final String language, final JsonNode own) {
        return new LanguageWordsDto(language, this.listDto(language, WordKind.VAGUE_LINKS, own),
                this.listDto(language, WordKind.EMPTY_ALTS, own));
    }

    private WordListDto listDto(final String language, final WordKind kind, final JsonNode own) {
        final JsonNode lists = own.path(language).path(kind.key());
        final List<String> defaults = new ArrayList<>(this.defaults(ALL, kind));
        defaults.addAll(this.defaults(language, kind));
        return new WordListDto(defaults, List.copyOf(this.words(lists.path(ADD))), List.copyOf(this.words(lists.path(IGNORE))));
    }

    /** Typed words, each once, compared the way the check compares them; empty ones left out. */
    private ObjectNode listsJson(final WordKind kind, final WordListDto given) {
        final ObjectNode lists = this.objectMapper.createObjectNode();
        lists.set(ADD, this.array(this.normalized(kind, given.add())));
        lists.set(IGNORE, this.array(this.normalized(kind, given.ignore())));
        return lists;
    }

    private Set<String> normalized(final WordKind kind, final List<String> words) {
        final Set<String> normalized = new LinkedHashSet<>();
        for (final String word : words) {
            final String one = kind.normalize(word);
            if (!one.isEmpty()) {
                normalized.add(one);
            }
        }
        return normalized;
    }

    private Set<String> words(final JsonNode array) {
        final Set<String> words = new LinkedHashSet<>();
        array.forEach(word -> words.add(word.asText()));
        return words;
    }

    private ArrayNode array(final Set<String> words) {
        final ArrayNode array = this.objectMapper.createArrayNode();
        words.forEach(array::add);
        return array;
    }

    /** CaYu's own words of a language (none for a language without a file). */
    private List<String> defaults(final String language, final WordKind kind) {
        final Map<WordKind, List<String>> lists = this.defaults.computeIfAbsent(language, this::load);
        return lists.getOrDefault(kind, List.of());
    }

    private Map<WordKind, List<String>> load(final String language) {
        try (InputStream in = AccessibilityWords.class.getResourceAsStream(DIRECTORY + language + ".json")) {
            if (in == null) {
                return Map.of();
            }
            final JsonNode file = this.objectMapper.readTree(in);
            final Map<WordKind, List<String>> lists = new LinkedHashMap<>();
            for (final WordKind kind : WordKind.values()) {
                lists.put(kind, List.copyOf(this.normalized(kind, List.copyOf(this.words(file.path(kind.key()))))));
            }
            return lists;
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
