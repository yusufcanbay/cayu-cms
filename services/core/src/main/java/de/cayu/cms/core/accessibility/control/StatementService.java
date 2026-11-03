package de.cayu.cms.core.accessibility.control;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.accessibility.boundary.BarrierDto;
import de.cayu.cms.core.accessibility.boundary.PageHintsDto;
import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.boundary.StatementDto.Jurisdiction;
import de.cayu.cms.core.accessibility.boundary.StatementDto.Status;
import de.cayu.cms.core.accessibility.boundary.StatementStateDto;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageUpdateDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.publish.control.SiteTexts;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jsoup.nodes.Entities;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The accessibility statement (EU model 2018/1523, § 7 BITV 2.0, Berlin template): what CaYu knows is filled in — the
 * barriers the check finds, dates, the method and tools, the feedback form, the body for complaints — what it cannot
 * know is asked in the admin; what is still missing stays a {@code [[…]]} spot, so the page stays offline until it is
 * filled in. The page is made or brought up to date as a draft: the person responsible checks and publishes it.
 */
@ApplicationScoped
public class StatementService {

    static final String KEY = "accessibilityStatement";
    private static final String GERMAN = "de";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN);
    /** Rules that are requirements of the BITV (EN 301 549); capitals and easy language are advice, no barriers. */
    private static final List<String> BARRIER_RULES = List.of("altMeaningless", "linkVague", "linkAddress", "linkSameText",
            "linkPdf", "boldParagraph", "headingJump", "videoWithoutCaptions");

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AccessibilityService accessibilityService;

    @Inject
    PageService pageService;

    @Inject
    FormService formService;

    @Inject
    MenuService menuService;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SignLanguageService signLanguageService;

    @Inject
    ObjectMapper objectMapper;

    private StatementTexts texts;

    @PostConstruct
    void loadTexts() {
        this.texts = new StatementTexts(this.objectMapper);
    }

    /** The statement as saved (null: none yet) and the barriers found on the pages now. */
    public Uni<StatementStateDto> get() {
        final Uni<StatementDto> saved = this.stored().map(stored -> stored == null ? null : this.toDto(stored));
        return saved.flatMap(statement -> this.automatic().map(found -> new StatementStateDto(statement, found)));
    }

    /** Saves the statement and makes its page (a draft) from it; the page goes into the footer of every page. */
    public Uni<StatementStateDto> write(final StatementDto given) {
        final Uni<List<BarrierDto>> automatic = this.automatic();
        final Uni<UUID> pageId = automatic.flatMap(found -> this.written(given, found));
        return pageId.invoke(id -> Log.infof("accessibility statement written, page %s", id)).flatMap(_ -> this.get());
    }

    /** Forgets the answers (the page made from them stays). */
    @WithTransaction
    public Uni<Void> forget() {
        return this.siteSettingRepository.deleteById(KEY)
                .invoke(_ -> Log.infof("accessibility statement settings removed"))
                .replaceWithVoid();
    }

    /** The page and the answers — in one transaction, after the barriers were found (which needs the website). */
    @WithTransaction
    Uni<UUID> written(final StatementDto given, final List<BarrierDto> automatic) {
        final List<BarrierDto> barriers = new ArrayList<>(automatic);
        barriers.addAll(given.barriers() == null ? List.of() : given.barriers());
        if (!barriers.isEmpty() && given.status() == Status.FULL) {
            return Uni.createFrom().failure(ApiErrors.badRequest("statement.fullWithBarriers"));
        }
        final Uni<SiteLanguages> languages = this.siteSettingsService.languages();
        return languages.flatMap(site -> {
            if (!site.languages().contains(GERMAN)) {
                return Uni.createFrom().failure(ApiErrors.badRequest("statement.germanOnly"));
            }
            return this.stored().flatMap(stored -> this.writtenWith(given, barriers, site, stored));
        });
    }

    private Uni<UUID> writtenWith(final StatementDto given, final List<BarrierDto> barriers, final SiteLanguages site,
                                  final JsonNode stored) {
        final LocalDate today = LocalDate.now(ZONE);
        final LocalDate created = stored == null ? today : LocalDate.parse(stored.path("created").asText(today.toString()));
        final UUID storedPage = stored == null ? null : this.uuid(stored.path("pageId").asText(null));
        final UUID storedForm = stored == null ? null : this.uuid(stored.path("formId").asText(null));
        final boolean easy = site.easyLanguages().contains(GERMAN);
        final Uni<UUID> formId = this.feedbackForm(storedForm, given.email());
        return formId.flatMap(form -> this.signLanguageService.pageId().flatMap(sign -> this.existingPage(storedPage).flatMap(page -> {
            final String slug = page == null ? this.texts.text("slug") : page.translations().get(GERMAN).slug();
            final SitePaths paths = new SitePaths(site.defaultLanguage(), view -> SiteTexts.messages(view).easyLanguagePath());
            final String easyPath = paths.of(PageType.PAGE, slug, Languages.easy(GERMAN));
            final Content content = new Content(given, barriers, created, today, form, easy, easyPath, sign);
            final ObjectNode blocks = this.content(content);
            final Uni<UUID> saved = this.savedPage(page, slug, blocks, easy);
            return saved.call(this::inFooter).call(id -> this.remember(given, created, today, id, form));
        })));
    }

    /** What the page is made of — the person's answers and what CaYu found. */
    private record Content(StatementDto given, List<BarrierDto> barriers, LocalDate created, LocalDate reviewed, UUID formId,
                           boolean easy, String easyPath, UUID signPageId) {
    }

    /** The barriers the check finds now, one per rule, with the pages they are on (a statement names areas). */
    private Uni<List<BarrierDto>> automatic() {
        return this.accessibilityService.forSite().map(this::barriersOf);
    }

    private List<BarrierDto> barriersOf(final List<PageHintsDto> pages) {
        final Map<String, Set<String>> pagesByRule = new LinkedHashMap<>();
        for (final PageHintsDto page : pages) {
            for (final AccessibilityHint hint : page.hints()) {
                pagesByRule.computeIfAbsent(hint.rule(), _ -> new LinkedHashSet<>()).add(page.title());
            }
        }
        final List<BarrierDto> barriers = new ArrayList<>();
        for (final String rule : BARRIER_RULES) {
            final Set<String> affected = pagesByRule.get(rule);
            if (affected != null) {
                final String where = this.texts.text("affected").replace("{pages}", String.join(", ", affected));
                final String description = this.texts.text("auto/" + rule + "/description") + " " + where;
                barriers.add(new BarrierDto(this.texts.text("auto/" + rule + "/title"), description, null, null, null));
            }
        }
        return barriers;
    }

    private ObjectNode content(final Content content) {
        final StatementDto given = content.given();
        final List<ObjectNode> blocks = new ArrayList<>();
        // with easy language the full statement is for the normal view, a short one for the easy view
        final String normal = content.easy() ? "normal" : null;
        // the other forms of the statement first (Berlin template): easy language, German Sign Language
        final String easyLink = content.easy() ? this.texts.text("easyLink", Map.of(), Map.of("easyPath", content.easyPath())) : "";
        final String signLink = content.signPageId() == null ? ""
                : this.texts.text("signLink", Map.of(), Map.of("signPageId", content.signPageId().toString()));
        if (!easyLink.isEmpty() || !signLink.isEmpty()) {
            blocks.add(this.text("other-forms", easyLink + signLink, normal));
        }
        final String scopeHeading = given.jurisdiction() == Jurisdiction.VOLUNTARY ? "headings/scopeVoluntary" : "headings/scope";
        blocks.add(this.heading("scope-h", this.texts.text(scopeHeading), 2, normal));
        final String law = this.texts.text("law/" + this.key(given.jurisdiction()), Map.of("organisation", given.organisation()), Map.of());
        final String scope = this.texts.text("scope", Map.of("address", this.siteConfig.baseUrl().strip()), Map.of());
        blocks.add(this.text("scope", law + scope, normal));
        blocks.add(this.heading("created-h", this.texts.text("headings/created"), 2, normal));
        final Map<String, String> dates = Map.of("created", DATE.format(content.created()), "reviewed", DATE.format(content.reviewed()));
        blocks.add(this.text("created", this.texts.text("created", dates, Map.of()), normal));
        blocks.add(this.heading("status-h", this.texts.text("headings/status"), 2, normal));
        blocks.add(this.text("status", this.texts.text("status/" + this.key(given.status())), normal));
        blocks.add(this.heading("barriers-h", this.texts.text("headings/barriers"), 2, normal));
        blocks.add(this.text("barriers", this.texts.text(content.barriers().isEmpty() ? "noBarriers" : "barriersIntro"), normal));
        for (int index = 0; index < content.barriers().size(); index++) {
            final BarrierDto barrier = content.barriers().get(index);
            blocks.add(this.heading("barrier-" + index + "-h", barrier.title(), 3, normal));
            blocks.add(this.text("barrier-" + index, this.barrierText(barrier), normal));
        }
        if (given.jurisdiction() == Jurisdiction.BERLIN && given.school()) {
            blocks.add(this.heading("exempt-h", this.texts.text("headings/exempt"), 2, normal));
            blocks.add(this.text("exempt", this.texts.text("exemptSchool"), normal));
        }
        blocks.add(this.heading("feedback-h", this.texts.text("headings/feedback"), 2, normal));
        blocks.add(this.text("feedback", this.texts.text("feedback", this.contact(given), Map.of()), normal));
        if (given.jurisdiction() != Jurisdiction.VOLUNTARY) {
            final String heading = given.jurisdiction() == Jurisdiction.BERLIN ? "headings/enforcementBerlin" : "headings/enforcement";
            blocks.add(this.heading("enforcement-h", this.texts.text(heading), 2, normal));
            blocks.add(this.text("enforcement", this.texts.text("enforcement/" + this.key(given.jurisdiction())), normal));
        }
        if (content.easy()) {
            blocks.addAll(this.easyBlocks(content));
        }
        if (content.formId() != null) {
            final ObjectNode form = this.objectMapper.createObjectNode().put("type", "form").put("id", "feedback-form");
            form.putObject("data").put("form", content.formId().toString());
            blocks.add(form);
        }
        final ObjectNode result = this.objectMapper.createObjectNode();
        result.putArray("blocks").addAll(blocks);
        return result;
    }

    /** The statement in easy language: the same in short sentences — the details stay in the full one. */
    private List<ObjectNode> easyBlocks(final Content content) {
        final List<ObjectNode> blocks = new ArrayList<>();
        final String easy = "easy";
        blocks.add(this.text("easy-law", this.texts.text("easy/law"), easy));
        final Map<String, String> reviewed = Map.of("reviewed", DATE.format(content.reviewed()));
        blocks.add(this.text("easy-created", this.texts.text("easy/created", reviewed, Map.of()), easy));
        blocks.add(this.text("easy-status", this.texts.text("easy/status/" + this.key(content.given().status())), easy));
        if (!content.barriers().isEmpty()) {
            final String titles = content.barriers().stream().map(barrier -> "<li>" + Entities.escape(barrier.title()) + "</li>")
                    .collect(Collectors.joining());
            blocks.add(this.text("easy-barriers", this.texts.text("easy/barriers", Map.of(), Map.of("titles", titles)), easy));
        }
        blocks.add(this.text("easy-feedback", this.texts.text("easy/feedback", this.contact(content.given()), Map.of()), easy));
        if (content.given().jurisdiction() != Jurisdiction.VOLUNTARY) {
            blocks.add(this.text("easy-enforcement", this.texts.text("easy/enforcement"), easy));
        }
        return blocks;
    }

    /** Phone and e-mail — two ways to get in touch; missing ones stay to be filled in. */
    private Map<String, String> contact(final StatementDto given) {
        return Map.of("contactName", this.orMissing(given.contactName(), "contactName"),
                "phone", this.orMissing(given.phone(), "phone"),
                "email", this.orMissing(given.email(), "email"));
    }

    private String barrierText(final BarrierDto barrier) {
        final Map<String, String> values = Map.of(
                "description", barrier.description() == null ? "" : barrier.description(),
                "measure", this.orMissing(barrier.measure(), "measure"),
                "schedule", this.orMissing(barrier.schedule(), "schedule"),
                "alternative", this.orMissing(barrier.alternative(), "alternative"));
        return this.texts.text("barrier", values, Map.of());
    }

    /** The answer, or the {@code [[…]]} spot that keeps the page offline until it is filled in. */
    private String orMissing(final String value, final String name) {
        return value == null || value.isBlank() ? this.texts.text("missing/" + name) : value.strip();
    }

    private ObjectNode heading(final String id, final String text, final int level, final String show) {
        final ObjectNode block = this.block("heading", id, show);
        final ObjectNode data = block.putObject("data");
        data.putObject("text").put(show == null || "normal".equals(show) ? GERMAN : Languages.easy(GERMAN), text);
        data.put("level", level);
        return block;
    }

    private ObjectNode text(final String id, final String html, final String show) {
        final ObjectNode block = this.block("text", id, show);
        final String view = "easy".equals(show) ? Languages.easy(GERMAN) : GERMAN;
        block.putObject("data").putObject("text").put(view, html);
        return block;
    }

    private ObjectNode block(final String type, final String id, final String show) {
        final ObjectNode block = this.objectMapper.createObjectNode().put("type", type).put("id", "statement-" + id);
        if (show != null) {
            block.put("show", show);
        }
        return block;
    }

    /** The form "report a barrier" — made once, its answers go to the e-mail address of the statement. */
    private Uni<UUID> feedbackForm(final UUID storedForm, final String email) {
        if (email == null || email.isBlank()) {
            return Uni.createFrom().item(storedForm);
        }
        final Uni<FormDto> existing = storedForm == null ? Uni.createFrom().nullItem()
                : this.formService.findById(storedForm).onFailure().recoverWithNull();
        return existing.flatMap(form -> {
            if (form != null) {
                final FormSaveDto same = new FormSaveDto(form.name(), email.strip(), form.definition());
                return this.formService.update(form.id(), same).map(FormDto::id);
            }
            final FormSaveDto made = new FormSaveDto(this.texts.text("form/name"), email.strip(), this.formDefinition());
            return this.formService.create(made).map(FormDto::id);
        });
    }

    private ObjectNode formDefinition() {
        final ObjectNode definition = this.objectMapper.createObjectNode();
        final ArrayNode fields = definition.putArray("fields");
        fields.addObject().put("id", "name").put("type", "text").put("autocomplete", "name")
                .putObject("label").put(GERMAN, this.texts.text("form/nameLabel"));
        fields.addObject().put("id", "email").put("type", "email").put("required", true).put("autocomplete", "email")
                .putObject("label").put(GERMAN, this.texts.text("form/emailLabel"));
        fields.addObject().put("id", "message").put("type", "textarea").put("required", true)
                .putObject("label").put(GERMAN, this.texts.text("form/messageLabel"));
        definition.putObject("submitLabel").put(GERMAN, this.texts.text("form/submit"));
        return definition;
    }

    /** The page made before — if it still exists. */
    private Uni<PageDto> existingPage(final UUID pageId) {
        if (pageId == null) {
            return Uni.createFrom().nullItem();
        }
        return this.pageService.findById(pageId).onFailure().recoverWithNull();
    }

    /** A new draft page, or the one made before with its new content (its former state stays as a version). */
    private Uni<UUID> savedPage(final PageDto page, final String slug, final ObjectNode content, final boolean easy) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>(page == null ? Map.of() : page.translations());
        translations.put(GERMAN, new TranslationDto(slug, this.texts.text("title"), null));
        if (easy) {
            translations.put(Languages.easy(GERMAN), new TranslationDto(null, this.texts.text("title"), null));
        }
        if (page == null) {
            return this.pageService.create(new PageCreateDto(PageType.PAGE, translations, content, null)).map(PageDto::id);
        }
        final PageUpdateDto update = new PageUpdateDto(translations, content, null, page.version());
        return this.pageService.update(page.id(), update).map(PageDto::id);
    }

    /** The statement is linked from every page — in the footer, like the legal notice. */
    private Uni<Void> inFooter(final UUID pageId) {
        return this.menuService.find(Menu.FOOTER).flatMap(items -> {
            if (items.stream().anyMatch(item -> pageId.equals(item.pageId()))) {
                return Uni.createFrom().voidItem();
            }
            final List<MenuItemDto> withStatement = new ArrayList<>(items);
            withStatement.add(new MenuItemDto(Map.of(GERMAN, this.texts.text("menuLabel")), pageId, null, false, null, false));
            return this.menuService.replace(Menu.FOOTER, withStatement).replaceWithVoid();
        });
    }

    private Uni<Void> remember(final StatementDto given, final LocalDate created, final LocalDate reviewed, final UUID pageId,
                               final UUID formId) {
        final StatementDto kept = new StatementDto(given.jurisdiction(), given.organisation().strip(), given.status(),
                given.contactName(), given.phone(), given.email(), given.school(), given.barriers(), created, reviewed, pageId);
        final ObjectNode value = this.objectMapper.valueToTree(kept);
        if (formId != null) {
            value.put("formId", formId.toString());
        }
        return this.siteSettingRepository.findById(KEY).flatMap(setting -> {
            if (setting != null) {
                setting.setValue(value);
                return Uni.createFrom().voidItem();
            }
            final SiteSetting first = new SiteSetting();
            first.setKey(KEY);
            first.setValue(value);
            return this.siteSettingRepository.persist(first).replaceWithVoid();
        });
    }

    private Uni<JsonNode> stored() {
        final Uni<SiteSetting> setting = this.siteSettingsService.find(KEY);
        return setting.map(found -> found == null ? null : found.getValue());
    }

    private StatementDto toDto(final JsonNode stored) {
        try {
            final ObjectNode copy = stored.deepCopy();
            copy.remove("formId");
            return this.objectMapper.treeToValue(copy, StatementDto.class);
        } catch (final JsonProcessingException exception) {
            Log.warnf("saved accessibility statement not readable: %s", exception.getMessage());
            return null;
        }
    }

    private String key(final Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private UUID uuid(final String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (final IllegalArgumentException _) {
            return null;
        }
    }
}
