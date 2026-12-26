package de.cayu.cms.core.accessibility.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.core.JacksonException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.jsoup.nodes.Entities;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.accessibility.boundary.BarrierDto;
import de.cayu.cms.core.accessibility.boundary.PageHintsDto;
import de.cayu.cms.core.accessibility.boundary.StatementDto.Status;
import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.boundary.StatementStateDto;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageUpdateDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.form.boundary.FormDto;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.control.FormJson;
import de.cayu.cms.core.form.control.FormService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SiteConfig;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.control.SiteJson;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The accessibility statement (EU model 2018/1523, § 7 BITV 2.0, Berlin template): what CaYu knows is filled in — the
 * barriers the check finds, dates, the method and tools, the feedback form, the body for complaints — what it cannot
 * know is asked in the admin; what is still missing stays a {@code [[…]]} spot, so the page stays offline until it is
 * filled in. The page is made or brought up to date as a draft: the person responsible checks and publishes it.
 */
@ApplicationScoped
public class StatementService {

    public static final String KEY = "accessibilityStatement";
    private static final String GERMAN = Languages.GERMAN;
    /** Saved with the answers (setting {@value #KEY}): when the statement was first made, its page and its form. */
    private static final String SAVED_CREATED = "created";
    public static final String FORM_ID = "formId";
    /** The blocks CaYu made last time — so an update knows what the people of the website changed (StatementMerge). */
    public static final String MADE = "made";
    /** Placeholders in the texts (accessibility-statement/de.json); an empty answer becomes the text "missing/<name>". */
    private static final String CREATED = "created";
    private static final String REVIEWED = "reviewed";
    private static final String CONTACT_NAME = "contactName";
    private static final String PHONE = "phone";
    private static final String EMAIL = "email";
    private static final String MEASURE = "measure";
    private static final String SCHEDULE = "schedule";
    private static final String ALTERNATIVE = "alternative";
    /** Texts of a barrier the check found: "auto/<rule>/title" and "auto/<rule>/description". */
    private static final String AUTO = "auto/";
    /** The block ids of a barrier: "barrier-0-h" (its heading), "barrier-0" (its text). */
    static final String BARRIER = "barrier-";
    /** Every block CaYu makes has an id with this at the start ({@code statement-scope}) — the people's own have others. */
    static final String ID_PREFIX = "statement-";
    /** A block that is a text and its text: id "scope", text "scope" (after the law). */
    private static final String SCOPE = "scope";
    private static final String FEEDBACK = "feedback";
    /** Components of the page and their fields. */
    /** Fields of the form "report a barrier" — their id is also what the browser may fill in. */
    private static final String FIELD_NAME = "name";
    private static final String FIELD_EMAIL = "email";
    /** The text of the page title (and of the easy view's title). */
    private static final String TITLE = "title";
    /** A date as people of the statement's language write it ("4. November 2026"). */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(GERMAN));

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
    FooterService footerService;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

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
        final LocalDate today = this.siteClock.today();
        final Saved before = this.saved(stored, today);
        final JsonNode madeBefore = stored == null ? null : stored.get(MADE);
        final Writing writing = new Writing(given, barriers, site, before.created(), today, madeBefore);
        final Uni<UUID> formId = this.feedbackForm(before.formId(), given.email());
        final Uni<UUID> signPageId = this.signLanguageService.pageId();
        final Uni<PageDto> page = this.existingPage(before.pageId());
        // one after another (concurrency 1): all share one database session, which takes no two at once
        return Uni.combine().all().unis(formId, signPageId, page).usingConcurrencyOf(1)
                .with(Around::new)
                .flatMap(around -> this.slugOf(around.page()).flatMap(slug -> this.pageWritten(writing, around, slug)));
    }

    /** The address of the page made before — or, for a new one, "barrierefreiheit" or the next free one, if the website has such a page already. */
    private Uni<String> slugOf(final PageDto page) {
        if (page == null) {
            return this.pageService.freeSlug(this.texts.text("slug"));
        }
        return Uni.createFrom().item(page.translations().get(GERMAN).slug());
    }

    /** What the page of the statement links or replaces: the feedback form, the page in sign language, the page made before (null: none yet). */
    private record Around(UUID formId, UUID signPageId, PageDto page) {
    }

    /**
     * A statement being written: the answers, all barriers, the languages of the website, when it was first made, today, and the blocks CaYu made the
     * last time (null: none yet).
     */
    private record Writing(StatementDto given, List<BarrierDto> barriers, SiteLanguages site, LocalDate created, LocalDate today, JsonNode madeBefore) {
    }

    private Uni<UUID> pageWritten(final Writing writing, final Around around, final String slug) {
        final PageDto page = around.page();
        final boolean easy = writing.site().easyLanguages().contains(GERMAN);
        final SitePaths paths = SitePaths.of(writing.site().defaultLanguage());
        final String easyPath = paths.of(PageType.PAGE, slug, Languages.easy(GERMAN));
        final Content content = new Content(writing.given(), writing.barriers(), writing.created(), writing.today(), around.formId(), easy, easyPath,
                around.signPageId());
        final ObjectNode made = this.content(content);
        final StatementMerge.Result merged = this.merged(page, made, writing.madeBefore());
        final ObjectNode pageContent = this.objectMapper.createObjectNode();
        pageContent.putArray(BlockJson.BLOCKS).addAll(merged.blocks());
        final Uni<UUID> saved = this.savedPage(page, slug, pageContent, easy);
        return saved.call(this::inFooter)
                .call(id -> {
                    // what was made, as it is now saved — kept for the next time, beside the answers
                    final Uni<ArrayNode> kept = this.madeAsSaved(id, made, merged, writing.madeBefore());
                    return kept.flatMap(madeNow -> this.remember(writing, id, around.formId(), madeNow));
                });
    }

    /** What was kept of the statement made before (see remember): when it was first made, its page and its form — or "today, none, none". */
    private record Saved(LocalDate created, UUID pageId, UUID formId) {
    }

    private Saved saved(final JsonNode stored, final LocalDate today) {
        if (stored == null) {
            return new Saved(today, null, null);
        }
        final LocalDate created = LocalDate.parse(stored.path(SAVED_CREATED).asString(today.toString()));
        final UUID pageId = TextRules.uuidOrNull(stored.path(SiteJson.PAGE_ID).asString(null));
        final UUID formId = TextRules.uuidOrNull(stored.path(FORM_ID).asString(null));
        return new Saved(created, pageId, formId);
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
        final Map<AccessibilityRule, Set<String>> pagesByRule = new LinkedHashMap<>();
        for (final PageHintsDto page : pages) {
            for (final AccessibilityHint hint : page.hints()) {
                pagesByRule.computeIfAbsent(hint.rule(), _ -> new LinkedHashSet<>()).add(page.title());
            }
        }
        final List<BarrierDto> barriers = new ArrayList<>();
        for (final AccessibilityRule rule : AccessibilityRule.values()) {
            final Set<String> affected = pagesByRule.get(rule);
            if (rule.inStatement() && affected != null) {
                final String where = this.texts.text("affected").replace("{pages}", String.join(", ", affected));
                final String description = this.texts.text(AUTO + rule.key() + "/description") + " " + where;
                barriers.add(new BarrierDto(this.texts.text(AUTO + rule.key() + "/title"), description, null, null, null));
            }
        }
        return barriers;
    }

    private ObjectNode content(final Content content) {
        final StatementDto given = content.given();
        final List<ObjectNode> blocks = new ArrayList<>();
        // with easy language the full statement is for the normal view, a short one for the easy view
        final String normal = content.easy() ? BlockJson.SHOW_NORMAL : null;
        // the other forms of the statement first (Berlin template): easy language, German Sign Language
        final String easyLink = content.easy() ? this.texts.text("easyLink", Map.of(), Map.of("easyPath", content.easyPath())) : "";
        final String signLink = content.signPageId() == null ? ""
                : this.texts.text("signLink", Map.of(), Map.of("signPageId", content.signPageId().toString()));
        if (!easyLink.isEmpty() || !signLink.isEmpty()) {
            blocks.add(this.text("other-forms", easyLink + signLink, normal));
        }
        // the law (a public body) and where to complain are up to the people of the website: they write them on the page
        blocks.add(this.heading("scope-h", this.texts.text("headings/scope"), 2, normal));
        final String law = this.texts.text("law", Map.of("organisation", given.organisation()), Map.of());
        final String scope = this.texts.text(SCOPE, Map.of("address", this.siteConfig.baseUrl().strip()), Map.of());
        blocks.add(this.text(SCOPE, law + scope, normal));
        blocks.add(this.heading("created-h", this.texts.text("headings/created"), 2, normal));
        final Map<String, String> dates = Map.of(CREATED, DATE.format(content.created()), REVIEWED, DATE.format(content.reviewed()));
        blocks.add(this.text(CREATED, this.texts.text(CREATED, dates, Map.of()), normal));
        blocks.add(this.heading("status-h", this.texts.text("headings/status"), 2, normal));
        blocks.add(this.text("status", this.texts.text("status/" + this.key(given.status())), normal));
        blocks.add(this.heading("barriers-h", this.texts.text("headings/barriers"), 2, normal));
        blocks.add(this.text("barriers", this.texts.text(content.barriers().isEmpty() ? "noBarriers" : "barriersIntro"), normal));
        for (int index = 0; index < content.barriers().size(); index++) {
            final BarrierDto barrier = content.barriers().get(index);
            blocks.add(this.heading(BARRIER + index + "-h", barrier.title(), 3, normal));
            blocks.add(this.text(BARRIER + index, this.barrierText(barrier), normal));
        }
        blocks.add(this.heading("feedback-h", this.texts.text("headings/feedback"), 2, normal));
        blocks.add(this.text(FEEDBACK, this.texts.text(FEEDBACK, this.contact(given), Map.of()), normal));
        if (content.easy()) {
            blocks.addAll(this.easyBlocks(content));
        }
        if (content.formId() != null) {
            final ObjectNode form = this.objectMapper.createObjectNode().put(BlockJson.TYPE, Components.FORM).put(BlockJson.ID, "feedback-form");
            form.putObject(BlockJson.DATA).put(Components.FIELD_FORM, content.formId().toString());
            blocks.add(form);
        }
        final ObjectNode result = this.objectMapper.createObjectNode();
        result.putArray(BlockJson.BLOCKS).addAll(blocks);
        return result;
    }

    /** The statement in easy language: the same in short sentences — the details stay in the full one. */
    private List<ObjectNode> easyBlocks(final Content content) {
        final List<ObjectNode> blocks = new ArrayList<>();
        final String easy = BlockJson.SHOW_EASY;
        blocks.add(this.text("easy-law", this.texts.text("easy/law"), easy));
        final Map<String, String> reviewed = Map.of(REVIEWED, DATE.format(content.reviewed()));
        blocks.add(this.text("easy-created", this.texts.text("easy/created", reviewed, Map.of()), easy));
        blocks.add(this.text("easy-status", this.texts.text("easy/status/" + this.key(content.given().status())), easy));
        if (!content.barriers().isEmpty()) {
            final String titles = content.barriers().stream().map(barrier -> "<li>" + Entities.escape(barrier.title()) + "</li>")
                    .collect(Collectors.joining());
            blocks.add(this.text("easy-barriers", this.texts.text("easy/barriers", Map.of(), Map.of("titles", titles)), easy));
        }
        blocks.add(this.text("easy-feedback", this.texts.text("easy/feedback", this.contact(content.given()), Map.of()), easy));
        return blocks;
    }

    /** Phone and e-mail — two ways to get in touch; missing ones stay to be filled in. */
    private Map<String, String> contact(final StatementDto given) {
        return Map.of(CONTACT_NAME, this.orMissing(given.contactName(), CONTACT_NAME),
                PHONE, this.orMissing(given.phone(), PHONE),
                EMAIL, this.orMissing(given.email(), EMAIL));
    }

    private String barrierText(final BarrierDto barrier) {
        final Map<String, String> values = Map.of(
                "description", barrier.description() == null ? "" : barrier.description(),
                MEASURE, this.orMissing(barrier.measure(), MEASURE),
                SCHEDULE, this.orMissing(barrier.schedule(), SCHEDULE),
                ALTERNATIVE, this.orMissing(barrier.alternative(), ALTERNATIVE));
        return this.texts.text("barrier", values, Map.of());
    }

    /** The answer, or the {@code [[…]]} spot that keeps the page offline until it is filled in. */
    private String orMissing(final String value, final String name) {
        final String answer = TextRules.strippedOrNull(value);
        if (answer == null) {
            return this.texts.text("missing/" + name);
        }
        return answer;
    }

    private ObjectNode heading(final String id, final String text, final int level, final String show) {
        final ObjectNode block = this.block(Components.HEADING, id, show);
        final ObjectNode data = block.putObject(BlockJson.DATA);
        // the statement is written in German: the heading of the everyday page, or of the easy one
        final String language;
        if (show == null || BlockJson.SHOW_NORMAL.equals(show)) {
            language = GERMAN;
        } else {
            language = Languages.easy(GERMAN);
        }
        data.putObject(Components.FIELD_TEXT).put(language, text);
        data.put(Components.FIELD_LEVEL, level);
        return block;
    }

    private ObjectNode text(final String id, final String html, final String show) {
        final ObjectNode block = this.block(Components.TEXT, id, show);
        final String view = BlockJson.SHOW_EASY.equals(show) ? Languages.easy(GERMAN) : GERMAN;
        block.putObject(BlockJson.DATA).putObject(Components.FIELD_TEXT).put(view, html);
        return block;
    }

    private ObjectNode block(final String type, final String id, final String show) {
        final ObjectNode block = this.objectMapper.createObjectNode().put(BlockJson.TYPE, type).put(BlockJson.ID, ID_PREFIX + id);
        if (show != null) {
            block.put(BlockJson.SHOW, show);
        }
        return block;
    }

    /** The form "report a barrier" — made once, its answers go to the e-mail address of the statement. */
    private Uni<UUID> feedbackForm(final UUID storedForm, final String email) {
        if (email == null || email.isBlank()) {
            return Uni.createFrom().item(storedForm);
        }
        final Uni<FormDto> existing = storedForm == null ? Uni.createFrom().nullItem()
                : this.formService.findById(storedForm).onFailure(NotFoundException.class).recoverWithNull();
        return existing.flatMap(form -> {
            if (form != null) {
                final FormSaveDto same = new FormSaveDto(form.name(), email.strip(), form.definition(), form.version());
                return this.formService.update(form.id(), same).map(FormDto::id);
            }
            final FormSaveDto made = new FormSaveDto(this.texts.text("form/name"), email.strip(), this.formDefinition(), null);
            return this.formService.create(made).map(FormDto::id);
        });
    }

    private ObjectNode formDefinition() {
        final ObjectNode definition = this.objectMapper.createObjectNode();
        final ArrayNode fields = definition.putArray(FormJson.FIELDS);
        fields.addObject().put(FormJson.ID, FIELD_NAME).put(FormJson.TYPE, FormJson.TYPE_TEXT).put(FormJson.AUTOCOMPLETE, FIELD_NAME)
                .putObject(FormJson.LABEL).put(GERMAN, this.texts.text("form/nameLabel"));
        fields.addObject().put(FormJson.ID, FIELD_EMAIL).put(FormJson.TYPE, FormJson.TYPE_EMAIL).put(FormJson.REQUIRED, true)
                .put(FormJson.AUTOCOMPLETE, FIELD_EMAIL).putObject(FormJson.LABEL).put(GERMAN, this.texts.text("form/emailLabel"));
        fields.addObject().put(FormJson.ID, "message").put(FormJson.TYPE, FormJson.TYPE_TEXTAREA).put(FormJson.REQUIRED, true)
                .putObject(FormJson.LABEL).put(GERMAN, this.texts.text("form/messageLabel"));
        fields.addObject().put(FormJson.ID, FormJson.CONSENT_ID).put(FormJson.TYPE, FormJson.TYPE_CONSENT).put(FormJson.REQUIRED, true);
        definition.putObject(FormJson.SUBMIT_LABEL).put(GERMAN, this.texts.text("form/submit"));
        return definition;
    }

    /** The page made before — if it still exists. */
    private Uni<PageDto> existingPage(final UUID pageId) {
        if (pageId == null) {
            return Uni.createFrom().nullItem();
        }
        return this.pageService.findById(pageId).onFailure(NotFoundException.class).recoverWithNull();
    }

    /** A new draft page, or the one made before with its new content (its former state stays as a version). */
    private Uni<UUID> savedPage(final PageDto page, final String slug, final ObjectNode content, final boolean easy) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>(page == null ? Map.of() : page.translations());
        translations.put(GERMAN, new TranslationDto(slug, this.texts.text(TITLE), null));
        if (easy) {
            translations.put(Languages.easy(GERMAN), new TranslationDto(null, this.texts.text(TITLE), null));
        }
        if (page == null) {
            return this.pageService.create(new PageCreateDto(PageType.PAGE, translations, content, null, null)).map(PageDto::id);
        }
        final PageUpdateDto update = new PageUpdateDto(translations, content, null, page.version());
        return this.pageService.update(page.id(), update).map(PageDto::id);
    }

    /**
     * The statement is linked from every page — in the footer, like the legal notice: a footer saved in the editor (ticket #45) names it among its
     * legal pages, one never saved still has its entries in the footer menu.
     */
    private Uni<Void> inFooter(final UUID pageId) {
        final Uni<Boolean> named = this.footerService.nameStatement(pageId);
        return named.flatMap(saved -> {
            if (saved) {
                return Uni.createFrom().voidItem();
            }
            return this.menuService.find(Menu.FOOTER).flatMap(items -> {
                if (items.stream().anyMatch(item -> pageId.equals(item.pageId()))) {
                    return Uni.createFrom().voidItem();
                }
                final List<MenuItemDto> withStatement = new ArrayList<>(items);
                withStatement.add(new MenuItemDto(Map.of(GERMAN, this.texts.text("menuLabel")), pageId, null, 0, null, false));
                return this.menuService.replace(Menu.FOOTER, withStatement).replaceWithVoid();
            });
        });
    }

    /**
     * The new blocks with what the people changed on the page since (StatementMerge) — a first statement is just what
     * CaYu made.
     */
    private StatementMerge.Result merged(final PageDto page, final ObjectNode made, final JsonNode madeBefore) {
        final List<JsonNode> now = blocks(made);
        if (page == null || page.content() == null) {
            return new StatementMerge.Result(now, List.of());
        }
        final List<JsonNode> before;
        if (madeBefore == null || !madeBefore.isArray()) {
            before = null;
        } else {
            before = blocks(madeBefore);
        }
        final StatementMerge.Result result = StatementMerge.merge(blocks(page.content()), now, before);
        if (!result.keptChanged().isEmpty()) {
            Log.infof("accessibility statement: kept %d blocks as changed on the page %s", result.keptChanged().size(), page.id());
        }
        return result;
    }

    /**
     * What CaYu made, as it is stored on the page now — saving a page tidies its blocks (sanitized text, order of the
     * fields), so the next update compares like with like. A block someone changed keeps what CaYu made before it.
     */
    private Uni<ArrayNode> madeAsSaved(final UUID pageId, final ObjectNode made, final StatementMerge.Result merged, final JsonNode madeBefore) {
        final Set<String> ours = new LinkedHashSet<>();
        made.path(BlockJson.BLOCKS).forEach(block -> ours.add(block.path(BlockJson.ID).asString()));
        ours.removeAll(merged.keptChanged());
        final Map<String, JsonNode> before = new LinkedHashMap<>();
        if (madeBefore != null) {
            madeBefore.forEach(block -> before.put(block.path(BlockJson.ID).asString(), block));
        }
        return this.pageService.findById(pageId).map(page -> {
            final ArrayNode kept = this.objectMapper.createArrayNode();
            for (final JsonNode block : page.content().path(BlockJson.BLOCKS)) {
                final String id = block.path(BlockJson.ID).asString();
                if (ours.contains(id)) {
                    kept.add(block);
                } else if (merged.keptChanged().contains(id) && before.containsKey(id)) {
                    kept.add(before.get(id));
                }
            }
            return kept;
        });
    }

    private static List<JsonNode> blocks(final JsonNode content) {
        final List<JsonNode> blocks = new ArrayList<>();
        final JsonNode list = content.isArray() ? content : content.path(BlockJson.BLOCKS);
        list.forEach(blocks::add);
        return blocks;
    }

    private Uni<Void> remember(final Writing writing, final UUID pageId, final UUID formId, final ArrayNode made) {
        final StatementDto given = writing.given();
        final StatementDto kept = new StatementDto(given.organisation().strip(), given.status(),
                given.contactName(), given.phone(), given.email(), given.barriers(), writing.created(), writing.today(), pageId);
        final ObjectNode value = this.objectMapper.valueToTree(kept);
        value.set(MADE, made);
        if (formId != null) {
            value.put(FORM_ID, formId.toString());
        }
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }

    private Uni<JsonNode> stored() {
        final Uni<SiteSetting> setting = this.siteSettingsService.find(KEY);
        return setting.map(found -> found == null ? null : found.getValue());
    }

    private StatementDto toDto(final JsonNode stored) {
        try {
            final ObjectNode copy = (ObjectNode) stored.deepCopy();
            copy.remove(FORM_ID);
            copy.remove(MADE);
            return this.objectMapper.treeToValue(copy, StatementDto.class);
        } catch (final JacksonException exception) {
            Log.warnf("saved accessibility statement not readable: %s", exception.getMessage());
            return null;
        }
    }

    private String key(final Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

}
