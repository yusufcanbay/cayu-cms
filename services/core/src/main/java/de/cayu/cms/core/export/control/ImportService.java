package de.cayu.cms.core.export.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.vertx.core.Context;
import io.vertx.core.Vertx;
import java.io.IOException;
import java.nio.file.Path;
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
import java.util.function.Function;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.WebApplicationException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.accessibility.boundary.LanguageWordsDto;
import de.cayu.cms.core.accessibility.boundary.StatementDto;
import de.cayu.cms.core.accessibility.boundary.WordListDto;
import de.cayu.cms.core.accessibility.control.AccessibilityWords;
import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.accessibility.control.WordKind;
import de.cayu.cms.core.address.boundary.AddressDto;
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
import de.cayu.cms.core.component.control.ContentSteps;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageContentValidator;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageRevisionRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import de.cayu.cms.core.form.boundary.FormSaveDto;
import de.cayu.cms.core.form.boundary.FormTargetDto;
import de.cayu.cms.core.form.control.FormDefinition;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.control.FormTargetRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.form.entity.FormTarget;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.media.control.MediaService;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.control.MenuService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.setting.boundary.HomePageDto;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.template.control.PageTemplateRepository;
import de.cayu.cms.core.template.entity.PageTemplate;

/**
 * An export ({@link ExportService}) brought back — from this website or from another CaYu: it replaces the website (pages, posts, menus, forms, the calendar, own page
 * templates, the settings of the website and its design), under the ids of the export, so the pages still name their photos and forms. Everything is
 * checked first, as if it were typed in; one thing wrong and nothing is changed. Before, the website as it was is kept on the server ({@link SiteBackups}).
 * Stay as they are: people and passkeys, the mail server, the AI check and the country (they belong to this server and its people, not to the content),
 * and media already there (an id the website has keeps its file). A webhook comes without its secret — that stays on the server it was made on — so its
 * answers go by mail until it is set up again.
 */
@ApplicationScoped
public class ImportService {

    /** Settings of the website an export brings (the rest of what it has is left alone, see above). */
    private static final List<String> REPLACED = List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE, SiteSettingsService.DESIGN,
            AddressService.KEY,
            StatementService.KEY, AccessibilityWords.KEY, SiteLaunch.KEY, CurrentTemplate.KEY);
    /** The key of an own website template, as SiteTemplates gives it: a UUID or small letters, digits, "-". "praxis" ✓, "01a1b246-ad77-…" ✓, "../x" ✗. */
    private static final Pattern TEMPLATE_KEY = Pattern.compile("^[a-z0-9-]{1,40}$");
    /** How the log names an import (audit.names in the admin). */
    public static final String LOGGED = "import";
    private static final String LEGAL = "legal";
    private static final String KEY = "key";
    private static final int MAX_TEMPLATE_NAME = 120;

    @Inject
    ImportArchive importArchive;

    @Inject
    ExportCalendar exportCalendar;

    @Inject
    SiteBackups siteBackups;

    @Inject
    PageService pageService;

    @Inject
    PageContentValidator contentValidator;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    FormRepository formRepository;

    @Inject
    FormTargetRepository formTargetRepository;

    @Inject
    PageTemplateRepository pageTemplateRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    MediaService mediaService;

    @Inject
    MenuService menuService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AccessibilityWords accessibilityWords;

    @Inject
    AuditService auditService;

    @Inject
    Validator validator;

    @Inject
    ObjectMapper objectMapper;

    /** What came in: pages and posts, forms, media made anew (those already there are not counted), webhooks to set up again. */
    public record Report(int pages, int forms, int media, int webhooks) {
    }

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
                ExportCalendar.Calendar calendar) {
    }

    /**
     * How the export comes in: an import from a file (the website kept before, everything replaced) — or the website online brought back after a new
     * version was tried ({@code SiteVersions}): its forms stayed in the database all along (with their webhooks), and the own page templates are tools
     * of both versions, so neither is replaced, nor is the calendar (both versions share it, like the media — its categories keep the rights of the
     * editorial team); nothing to keep before, the new version was kept as a template.
     */
    record Mode(boolean backup, Set<UUID> keptForms, boolean templates, boolean calendar) {

        static final Mode IMPORT = new Mode(true, Set.of(), true, true);
    }

    public Uni<Report> importFile(final Path upload) {
        return this.run(upload, Mode.IMPORT, this.importArchive::read);
    }

    /** The website online again, from the export kept when a new version was started; {@code keptForms}: its forms, which never left. */
    public Uni<Report> restore(final Path kept, final Set<UUID> keptForms) {
        return this.run(kept, new Mode(false, keptForms, false, false), this.importArchive::readOwn);
    }

    private Uni<Report> run(final Path zip, final Mode mode, final Function<Path, ImportArchive.Read> reader) {
        // the media later go back to this context, so it is kept for the whole import
        final Context context = Vertx.currentContext();
        final Uni<ImportArchive.Read> read = Workers.blocking(context, () -> reader.apply(zip));
        return read.flatMap(found -> this.imported(found, mode, context)
                .onTermination().invoke(() -> this.importArchive.delete(found.directory())));
    }

    private Uni<Report> imported(final ImportArchive.Read read, final Mode mode, final Context context) {
        final Uni<Plan> planned = Workers.blocking(context, () -> this.planned(read, mode));
        final Uni<Void> kept;
        if (mode.backup()) {
            kept = this.siteBackups.keep().replaceWithVoid();
        } else {
            kept = Uni.createFrom().voidItem();
        }
        return planned.flatMap(plan -> kept
                .chain(() -> this.existingMedia())
                .flatMap(existing -> this.mediaMade(plan, existing))
                .flatMap(made -> this.replaced(plan, mode)
                        .onFailure().call(() -> this.mediaRemoved(made))
                        .map(_ -> new Report(plan.pages().size(), plan.forms().size(), made.size(), plan.webhooks()))))
                .invoke(report -> Log.infof("export imported: %d pages, %d forms, %d media, %d webhooks to set up again", report.pages(), report.forms(),
                        report.media(), report.webhooks()));
    }

    /** The ids of the media the website has — their files stay, the export does not bring them again. */
    @WithSession
    Uni<Set<UUID>> existingMedia() {
        return this.mediaRepository.listAll().map(media -> {
            final Set<UUID> ids = new HashSet<>();
            media.forEach(medium -> ids.add(medium.getId()));
            return ids;
        });
    }

    /** Each new medium like an upload, one after another, in its own transaction; the ids made. */
    private Uni<List<UUID>> mediaMade(final Plan plan, final Set<UUID> existing) {
        final List<UUID> made = new ArrayList<>();
        return Multi.createFrom().iterable(plan.media().entrySet())
                .filter(entry -> !existing.contains(entry.getKey()))
                .onItem().transformToUniAndConcatenate(entry -> this.mediaService.imported(entry.getKey(), entry.getValue().file(), entry.getValue().fileName(),
                                plan.altTexts().getOrDefault(entry.getKey(), Map.of()))
                        .invoke(_ -> made.add(entry.getKey())))
                .collect().last()
                .map(_ -> made)
                .onFailure().call(() -> this.mediaRemoved(made));
    }

    /** The media made for an import that failed later — the website stays as it was. */
    private Uni<Void> mediaRemoved(final List<UUID> made) {
        return Multi.createFrom().iterable(made)
                .onItem().transformToUniAndConcatenate(id -> this.mediaService.delete(id).onFailure().recoverWithNull())
                .collect().last().replaceWithVoid();
    }

    /** The old website out, the export in — all in one transaction. */
    @WithTransaction
    Uni<Void> replaced(final Plan plan, final Mode mode) {
        return this.emptied(mode)
                .chain(() -> this.siteSettingsService.saveSite(plan.site()))
                .chain(() -> this.persisted(plan))
                .chain(() -> this.calendarReplaced(plan))
                .chain(() -> this.menusSaved(plan.menus()))
                .chain(() -> this.settingsSaved(plan))
                .chain(() -> this.auditService.record(AuditAction.RESTORED, AuditEntity.SITE_SETTING, LOGGED));
    }

    private Uni<Void> emptied(final Mode mode) {
        final Uni<Long> templates;
        if (mode.templates()) {
            templates = this.pageTemplateRepository.deleteAll();
        } else {
            templates = Uni.createFrom().item(0L);
        }
        // pages take their translations, versions and menu entries with them, forms their further recipients (ON DELETE CASCADE)
        return this.pageRepository.deleteAll()
                .chain(() -> this.formRepository.deleteAllBut(mode.keptForms()))
                .chain(() -> templates)
                .chain(() -> this.menuService.replace(Menu.MAIN, List.of()))
                .chain(() -> this.menuService.replace(Menu.FOOTER, List.of()))
                .chain(() -> Multi.createFrom().iterable(REPLACED)
                        .onItem().transformToUniAndConcatenate(key -> this.siteSettingRepository.deleteById(key))
                        .collect().last())
                .chain(() -> this.pageRepository.flush())
                .replaceWithVoid();
    }

    private Uni<Void> persisted(final Plan plan) {
        return Multi.createFrom().iterable(plan.forms())
                .onItem().transformToUniAndConcatenate(form -> this.formRepository.persist(form))
                .collect().last()
                .chain(() -> Multi.createFrom().iterable(plan.targets())
                        .onItem().transformToUniAndConcatenate(target -> this.formTargetRepository.persist(target))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.pages())
                        .onItem().transformToUniAndConcatenate(page -> this.pageRepository.persist(page))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.templates())
                        .onItem().transformToUniAndConcatenate(template -> this.pageTemplateRepository.persist(template))
                        .collect().last())
                .chain(() -> this.pageRepository.flush())
                .chain(() -> this.revisionsPersisted(plan.revisions()));
    }

    /** The versions with the times of the export (persisting sets them to now, so they are set again afterwards). */
    private Uni<Void> revisionsPersisted(final List<Revision> revisions) {
        return Multi.createFrom().iterable(revisions)
                .onItem().transformToUniAndConcatenate(revision -> {
                    final PageRevision entity = PageRevision.imported(revision.page(), revision.reason(), revision.translations(), revision.content());
                    entity.setId(revision.id());
                    return this.pageRevisionRepository.persist(entity);
                })
                .collect().last()
                .chain(() -> this.pageRevisionRepository.flush())
                .chain(() -> Multi.createFrom().iterable(revisions)
                        .onItem().transformToUniAndConcatenate(revision -> this.pageRevisionRepository.keepDates(revision.id(), revision.created(), revision.modified()))
                        .collect().last())
                .replaceWithVoid();
    }

    /** The calendar of the export — none to replace when going back from a new version (null). */
    private Uni<Void> calendarReplaced(final Plan plan) {
        if (plan.calendar() == null) {
            return Uni.createFrom().voidItem();
        }
        return this.exportCalendar.replaced(plan.calendar());
    }

    private Uni<Void> menusSaved(final Map<Menu, List<MenuItemDto>> menus) {
        return Multi.createFrom().iterable(menus.entrySet())
                .onItem().transformToUniAndConcatenate(menu -> this.menuService.replace(menu.getKey(), menu.getValue()))
                .collect().last()
                .replaceWithVoid();
    }

    private Uni<Void> settingsSaved(final Plan plan) {
        final Uni<?> design;
        if (plan.design() != null) {
            design = this.siteSettingsService.saveDesign(plan.design());
        } else {
            design = Uni.createFrom().voidItem();
        }
        return design
                .chain(() -> Multi.createFrom().iterable(plan.settings().entrySet())
                        .onItem().transformToUniAndConcatenate(setting -> this.siteSettingRepository.upsert(setting.getKey(), setting.getValue()))
                        .collect().last())
                .chain(() -> Multi.createFrom().iterable(plan.words())
                        .onItem().transformToUniAndConcatenate(words -> this.accessibilityWords.save(words))
                        .collect().last())
                .replaceWithVoid();
    }

    // ---- checks: everything of the export as if it were typed in, before anything is changed ----

    /**
     * Whether search engines may take up the website: a file from elsewhere does not decide it (a demo exported with "no" would hide the real website
     * — null keeps the one saved here); the website online brought back keeps its own.
     */
    private SiteSettingsDto searchEnginesOf(final SiteSettingsDto site, final Mode mode) {
        if (!mode.backup()) {
            return site;
        }
        return new SiteSettingsDto(site.name(), site.defaultLanguage(), site.languages(), site.easyLanguages(), site.footerText(), null);
    }

    private Plan planned(final ImportArchive.Read read, final Mode mode) {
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
        final Map<UUID, Map<String, String>> altTexts = this.altTexts(content.path(ExportJson.MEDIA), read.media());
        final Set<UUID> formIds = new HashSet<>();
        forms.forEach(form -> formIds.add(form.getId()));
        formIds.addAll(mode.keptForms());
        final Map<String, JsonNode> kept = this.keptSettings(settings, pages.keySet(), formIds, languages, contentVersion);
        final List<LanguageWordsDto> words = this.words(settings.path(AccessibilityWords.KEY), languages);
        final DesignDto design = this.design(settings);
        final ExportCalendar.Calendar calendar = this.calendar(content, languages, mode);
        return new Plan(site, languages, design, List.copyOf(pages.values()), revisions, forms, targets, menus, templates, kept, words, read.media(),
                altTexts, webhooks, calendar);
    }

    /** The calendar of the export, checked — an older export has none (the website it came from had none); null: the calendar stays. */
    private ExportCalendar.Calendar calendar(final JsonNode content, final SiteLanguages languages, final Mode mode) {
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

    private Map<UUID, Page> pages(final JsonNode list, final SiteLanguages languages, final ContentVersion contentVersion) {
        final Map<UUID, Page> pages = new LinkedHashMap<>();
        // an address once per kind and language view, as the editor keeps it
        final Set<String> addresses = new HashSet<>();
        for (final JsonNode node : list) {
            final UUID id = this.id(node);
            final PageType type = this.enumOf(PageType.class, node.path(ExportJson.TYPE).asText());
            final PageStatus status = this.enumOf(PageStatus.class, node.path(ExportJson.STATUS).asText());
            final Map<String, TranslationDto> translations = new LinkedHashMap<>();
            final Map<String, TranslationDto> published = new LinkedHashMap<>();
            node.path(ExportJson.TRANSLATIONS).properties().forEach(view -> {
                final JsonNode texts = view.getValue();
                translations.put(view.getKey(), this.valid(new TranslationDto(texts.path(ExportJson.SLUG).asText(null), texts.path(ExportJson.TITLE).asText(null),
                        texts.path(ExportJson.DESCRIPTION).asText(null))));
                if (texts.hasNonNull(ExportJson.PUBLISHED_TITLE)) {
                    published.put(view.getKey(), this.valid(new TranslationDto(null, texts.path(ExportJson.PUBLISHED_TITLE).asText(),
                            texts.path(ExportJson.PUBLISHED_DESCRIPTION).asText(null))));
                }
            });
            // the view of each translation like a saved one: a language key ("de", "en-GB", "de-x-easy"), nothing else
            if (translations.isEmpty() || !translations.keySet().stream().allMatch(key -> key.matches(Languages.KEY_PATTERN))) {
                throw this.bad();
            }
            this.pageService.checkTranslationRules(type, translations, languages, translations.keySet());
            for (final Map.Entry<String, TranslationDto> translation : translations.entrySet()) {
                if (translation.getValue().slug() != null && !addresses.add(type + " " + translation.getKey() + " " + translation.getValue().slug())) {
                    throw ApiErrors.conflict("page.slugTaken");
                }
            }
            final Set<String> views = this.viewsOf(languages, translations.keySet());
            final Page page = new Page();
            page.setId(id);
            page.setType(type);
            page.setStatus(status);
            page.setContent(this.blocks("page", id, node.path(ExportJson.CONTENT), contentVersion, views));
            if (node.hasNonNull(ExportJson.PUBLISHED_CONTENT)) {
                page.setPublishedContent(this.blocks("published page", id, node.path(ExportJson.PUBLISHED_CONTENT), contentVersion, views));
            }
            page.setPublishedAt(this.instant(node.path(ExportJson.PUBLISHED_AT)));
            if (type == PageType.POST) {
                page.setPostDate(this.date(node.path(ExportJson.POST_DATE)));
            }
            translations.forEach((view, texts) -> {
                final PageTranslation translation = new PageTranslation();
                translation.setSlug(texts.slug());
                translation.setTitle(texts.title().strip());
                translation.setDescription(texts.description());
                final TranslationDto online = published.get(view);
                if (online != null) {
                    translation.restorePublished(online.title(), online.description());
                }
                page.getTranslations().put(view, translation);
            });
            if (pages.put(id, page) != null) {
                throw this.bad();
            }
        }
        return pages;
    }

    private List<Revision> revisions(final JsonNode list, final Map<UUID, Page> pages, final SiteLanguages languages, final ContentVersion contentVersion) {
        final List<Revision> revisions = new ArrayList<>();
        for (final JsonNode node : list) {
            final Page page = pages.get(TextRules.uuidOrNull(node.path(ExportJson.PAGE_ID).asText()));
            if (page == null) {
                throw this.bad();
            }
            final ObjectNode translations = this.objectMapper.createObjectNode();
            node.path(ExportJson.TRANSLATIONS).properties().forEach(view -> {
                final JsonNode texts = view.getValue();
                if (!view.getKey().matches(Languages.KEY_PATTERN)) {
                    throw this.bad();
                }
                final TranslationDto valid = this.valid(new TranslationDto(texts.path(PageRevision.SLUG).asText(null), texts.path(PageRevision.TITLE).asText(null),
                        texts.path(PageRevision.DESCRIPTION).asText(null)));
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
            revisions.add(new Revision(this.id(node), page, this.enumOf(RevisionReason.class, node.path(ExportJson.REASON).asText()), translations, content,
                    created, modified));
        }
        return revisions;
    }

    /** The forms and their further recipients; the number of webhooks left out (they need their secret, which stays on the server it was made on). */
    private int forms(final JsonNode list, final SiteLanguages languages, final List<Form> forms, final List<FormTarget> targets, final boolean withoutConsent) {
        int webhooks = 0;
        final Set<UUID> ids = new HashSet<>();
        for (final JsonNode node : list) {
            final JsonNode exported = node.path(ExportJson.DEFINITION).deepCopy();
            if (withoutConsent) {
                // older export: the consent was no field yet, the website always asked for it below the fields
                FormDefinition.withConsentAtEnd(exported);
            }
            final FormSaveDto dto = this.valid(new FormSaveDto(node.path(ExportJson.NAME).asText(null), node.path(ExportJson.RECIPIENT_EMAIL).asText(null),
                    exported));
            final Form form = new Form();
            form.setId(this.id(node));
            form.setName(dto.name().strip());
            form.setRecipientEmail(TextRules.strippedOrNull(dto.recipientEmail()));
            form.setDefinition(FormDefinition.validate(dto.definition(), languages.views()));
            if (!ids.add(form.getId())) {
                throw this.bad();
            }
            if (node.hasNonNull(ExportJson.WEBHOOK_URL)) {
                webhooks++;
            }
            forms.add(form);
            for (final JsonNode given : node.path(ExportJson.TARGETS)) {
                final FormTargetDto valid = this.valid(new FormTargetDto(null, given.path(ExportJson.NAME).asText(null),
                        given.path(ExportJson.RECIPIENT_EMAIL).asText(null), null, null, null, false));
                final FormTarget target = new FormTarget();
                target.setId(this.id(given));
                target.setFormId(form.getId());
                target.setName(valid.name().strip());
                target.setRecipientEmail(valid.recipientEmail().strip());
                if (given.hasNonNull(ExportJson.WEBHOOK_URL)) {
                    webhooks++;
                }
                targets.add(target);
            }
        }
        return webhooks;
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
            final Menu menu = this.enumOf(Menu.class, node.path(ExportJson.MENU).asText());
            final UUID parent = TextRules.uuidOrNull(node.path(ExportJson.PARENT_ID).asText(null));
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
            final UUID pageId = TextRules.uuidOrNull(node.path(ExportJson.PAGE_ID).asText(null));
            if (pageId != null && !pages.contains(pageId)) {
                throw this.bad();
            }
            final String url = node.path(ExportJson.URL).asText(null);
            if (url != null && !Urls.isSafe(url)) {
                // a link the website leaves out as well (javascript: …) — with what is below it, the menu keeps its levels
                Log.warnf("import: a menu entry with a link the website does not show left out");
                continue;
            }
            final Map<String, String> labels = new LinkedHashMap<>();
            node.path(ExportJson.LABELS).properties().forEach(label -> labels.put(label.getKey(), label.getValue().asText()));
            items.add(this.valid(new MenuItemDto(labels, pageId, url, level, node.path(ExportJson.ICON).asText(null),
                    node.path(ExportJson.BUTTON).asBoolean(false))));
            this.addInOrder(children.getOrDefault(this.id(node), List.of()), level + 1, children, pages, items);
        }
    }

    private List<PageTemplate> templates(final JsonNode list, final SiteLanguages languages, final ContentVersion contentVersion) {
        final List<PageTemplate> templates = new ArrayList<>();
        for (final JsonNode node : list) {
            final String name = node.path(ExportJson.NAME).asText("").strip();
            if (name.isEmpty() || name.length() > MAX_TEMPLATE_NAME) {
                throw this.bad();
            }
            final PageTemplate template = new PageTemplate();
            template.setId(this.id(node));
            template.setName(name);
            template.setContent(this.blocks("page template", template.getId(), node.path(ExportJson.CONTENT), contentVersion, languages.views()));
            templates.add(template);
        }
        return templates;
    }

    /** The descriptions of the media in the ZIP, by id — each medium the export lists must be in it. */
    private Map<UUID, Map<String, String>> altTexts(final JsonNode list, final Map<UUID, ImportArchive.Medium> files) {
        final Map<UUID, Map<String, String>> altTexts = new HashMap<>();
        for (final JsonNode node : list) {
            final UUID id = this.id(node);
            if (!files.containsKey(id)) {
                throw this.bad();
            }
            final Map<String, String> texts = new LinkedHashMap<>();
            node.path(ExportJson.ALT_TEXTS).properties().forEach(text -> {
                final String value = text.getValue().asText("");
                if (!text.getKey().matches(Languages.KEY_PATTERN) || value.length() > 300) {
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
                                               final ContentVersion contentVersion) {
        final Map<String, JsonNode> kept = new LinkedHashMap<>();
        for (final String key : List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE)) {
            final JsonNode value = settings.path(key);
            if (value.isMissingNode()) {
                continue;
            }
            final HomePageDto page = this.read(value, HomePageDto.class);
            if (page.pageId() != null && pages.contains(page.pageId())) {
                kept.put(key, value);
            }
        }
        final JsonNode launch = settings.path(SiteLaunch.KEY);
        if (!launch.isMissingNode()) {
            final ObjectNode reminder = this.objectMapper.createObjectNode();
            final ArrayNode legal = reminder.putArray(LEGAL);
            for (final JsonNode id : launch.path(LEGAL)) {
                if (pages.contains(TextRules.uuidOrNull(id.asText()))) {
                    legal.add(id.asText());
                }
            }
            kept.put(SiteLaunch.KEY, reminder);
        }
        final JsonNode template = settings.path(CurrentTemplate.KEY);
        if (!template.isMissingNode()) {
            if (!TEMPLATE_KEY.matcher(template.path(KEY).asText("")).matches()) {
                throw this.bad();
            }
            // a key of another server names no template here — CurrentTemplate then finds none
            kept.put(CurrentTemplate.KEY, template);
        }
        final JsonNode statement = settings.path(StatementService.KEY);
        if (!statement.isMissingNode()) {
            kept.put(StatementService.KEY, this.statement(statement, pages, forms, languages, contentVersion));
        }
        // after all blocks: older ones bring theirs along
        if (!contentVersion.addresses().list().isEmpty()) {
            kept.put(AddressService.KEY, AddressBook.stored(contentVersion.addresses().list()));
        }
        return kept;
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
        final UUID formId = TextRules.uuidOrNull(value.path(StatementService.FORM_ID).asText(null));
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
        final UUID id = TextRules.uuidOrNull(node.path(ExportJson.ID).asText(null));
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
        if (!value.isTextual()) {
            return null;
        }
        try {
            return Instant.parse(value.asText());
        } catch (final DateTimeParseException exception) {
            // no time: the file is no export of CaYu
            throw this.bad();
        }
    }

    private LocalDate date(final JsonNode value) {
        if (!value.isTextual()) {
            return null;
        }
        try {
            return LocalDate.parse(value.asText());
        } catch (final DateTimeParseException exception) {
            // no date: the file is no export of CaYu
            throw this.bad();
        }
    }

    private <T> T read(final JsonNode value, final Class<T> type) {
        try {
            return this.objectMapper.treeToValue(value, type);
        } catch (final IOException exception) {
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
