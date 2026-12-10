package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.auth.control.AppUserRepository;
import de.cayu.cms.core.auth.control.CurrentUser;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.Urls;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.component.control.MissingText;
import de.cayu.cms.core.content.boundary.MissingTextDto;
import de.cayu.cms.core.content.boundary.PageCreateDto;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.PageSummaryDto;
import de.cayu.cms.core.content.boundary.PageUpdateDto;
import de.cayu.cms.core.content.boundary.RevisionDto;
import de.cayu.cms.core.content.boundary.RevisionSummaryDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.boundary.ViewStateDto;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import de.cayu.cms.core.extension.control.ExtensionBlocks;
import de.cayu.cms.core.form.control.FormRepository;
import de.cayu.cms.core.form.entity.Form;
import de.cayu.cms.core.media.control.MediaRepository;
import de.cayu.cms.core.publish.control.SiteClock;
import de.cayu.cms.core.publish.control.SitePaths;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.template.control.PageTemplateService;

/**
 * Pages: drafts, publishing, revisions. Every change writes a revision snapshot and an audit event in the
 * same transaction.
 */
@ApplicationScoped
public class PageService {

    /** A view that is not switched on for the site. */
    private static final String INVALID_VIEW = "preview.invalidView";
    /** Saves of one person within this time go into one revision (autosave saves every few seconds). */
    static final Duration SAVE_SESSION = Duration.ofMinutes(10);

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    PageContentValidator contentValidator;

    @Inject
    ExtensionBlocks extensionBlocks;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    AuditService auditService;

    @Inject
    PageTemplateService pageTemplateService;

    @Inject
    CurrentUser currentUser;


    @Inject
    AppUserRepository appUserRepository;

    @Inject
    MediaRepository mediaRepository;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteClock siteClock;

    @Inject
    FormRepository formRepository;

    @WithTransaction
    public Uni<List<PageSummaryDto>> findAll(final PageType type) {
        return this.pageRepository.findAllSorted(type)
                .flatMap(pages -> this.mediaRepository.altTexts()
                        .map(altTexts -> pages.stream().map(page -> this.toSummaryDto(page, altTexts)).toList()));
    }

    /**
     * Pages whose draft or published content links to this one ({@code page:<id>} in a button, card, …) — asked before
     * it is deleted, because those links would fall away.
     */
    @WithTransaction
    public Uni<List<UUID>> findLinkingTo(final UUID id) {
        final String link = Urls.PAGE_PREFIX + id;
        return this.pageRepository.findAllSorted(null)
                .map(pages -> pages.stream()
                        .filter(page -> !page.getId().equals(id))
                        .filter(page -> contains(page.getContent(), link) || contains(page.getPublishedContent(), link))
                        .map(Page::getId)
                        .toList());
    }

    /** A button's link ({@code "page:<id>"}) or one in formatted text ({@code href=\"page:<id>\"}). */
    private static boolean contains(final JsonNode content, final String link) {
        return content != null && content.toString().contains(link);
    }

    @WithTransaction
    public Uni<PageDto> findById(final UUID id) {
        return this.findPage(id).flatMap(this::toDto);
    }

    @WithTransaction
    public Uni<PageDto> create(final PageCreateDto dto) {
        return this.create(dto, null);
    }

    /**
     * An address for a page CaYu makes itself (sign language, accessibility statement): {@code wanted} — or, if a page has
     * that address in German already, {@code wanted-2} and so on.
     */
    @WithSession
    public Uni<String> freeSlug(final String wanted) {
        return this.freeSlug(wanted, 1);
    }

    private Uni<String> freeSlug(final String wanted, final int number) {
        final String slug = number == 1 ? wanted : wanted + "-" + number;
        final Uni<Boolean> taken = this.pageRepository.isSlugTaken(PageType.PAGE, Languages.GERMAN, slug, null);
        return taken.flatMap(isTaken -> isTaken ? this.freeSlug(wanted, number + 1) : Uni.createFrom().item(slug));
    }

    /** Like {@link #create(PageCreateDto)}, for a post with its date from elsewhere (an import). */
    @WithTransaction
    public Uni<PageDto> create(final PageCreateDto dto, final LocalDate postDate) {
        return this.targetsByAdminsOnly(null, dto.content())
                .flatMap(ignored -> this.checkTranslations(dto.type(), dto.translations(), null, Set.of()))
                .flatMap(languages -> this.initialContent(dto, languages.views()).flatMap(initial -> {
                    final JsonNode content = this.contentValidator.validate(initial, null, languages.views());
                    final Page page = new Page();
                    page.setType(dto.type());
                    page.setStatus(PageStatus.DRAFT);
                    page.setContent(content);
                    if (postDate != null && dto.type() == PageType.POST) {
                        page.setPostDate(postDate);
                    }
                    this.applyTranslations(page, dto.translations());
                    return this.pageRepository.persist(page);
                }))
                .call(page -> this.snapshot(page, RevisionReason.CREATED, AuditAction.CREATED))
                .invoke(page -> Log.infof("page %s created", page.getId()))
                .flatMap(this::toDto);
    }

    @WithTransaction
    public Uni<PageDto> update(final UUID id, final PageUpdateDto dto) {
        return this.findPage(id)
                .invoke(page -> {
                    if (!page.getVersion().equals(dto.version())) {
                        throw ApiErrors.conflict("versionConflict");
                    }
                })
                .call(page -> this.targetsByAdminsOnly(page.getContent(), dto.content()))
                .call(page -> {
                    final Uni<Map<String, ComponentSchema>> extensions = this.extensionSchemasFor(dto.content());
                    return extensions.flatMap(found -> this.checkTranslations(page.getType(), dto.translations(), page.getId(),
                                page.getTranslations().keySet())
                        .invoke(languages -> {
                            final JsonNode content = this.contentValidator.validate(dto.content(), page.getContent(),
                                    this.editableViews(languages, page), found);
                            this.applyTranslations(page, dto.translations());
                            page.setContent(content);
                            if (dto.postDate() != null && page.getType() == PageType.POST) {
                                page.setPostDate(dto.postDate());
                            }
                        }));
                })
                .call(page -> this.snapshot(page, RevisionReason.SAVED, AuditAction.UPDATED))
                .invoke(_ -> Log.infof("page %s updated", id))
                .flatMap(this::toDto);
    }

    /** The blocks of programs next to CaYu, asked only when the content has one of theirs (else nobody is asked anything). */
    private Uni<Map<String, ComponentSchema>> extensionSchemasFor(final JsonNode content) {
        for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
            if (block.path(BlockJson.TYPE).asText().startsWith(ExtensionBlocks.TYPE_PREFIX)) {
                return this.extensionBlocks.schemas();
            }
        }
        return Uni.createFrom().item(Map.of());
    }

    /**
     * Where the answers of a form block go (its target) is chosen by admins only — anybody else may keep it as it is or
     * remove the block, not set or change it: a target is someone's mail address or a system that takes the answers.
     */
    private Uni<Void> targetsByAdminsOnly(final JsonNode before, final JsonNode after) {
        final Map<String, String> was = formTargets(before);
        final Map<String, String> now = formTargets(after);
        final boolean changed = now.entrySet().stream()
                .anyMatch(entry -> !Objects.equals(entry.getValue(), was.get(entry.getKey())));
        if (!changed) {
            return Uni.createFrom().voidItem();
        }
        return this.currentUser.isAdmin().invoke(admin -> {
            if (!admin) {
                throw ApiErrors.badRequest("form.targetAdminOnly");
            }
        }).replaceWithVoid();
    }

    /** Form blocks of a content by their id, with their target (null = the form's own). */
    private static Map<String, String> formTargets(final JsonNode content) {
        final Map<String, String> targets = new HashMap<>();
        if (content == null) {
            return targets;
        }
        for (final JsonNode block : content.path(BlockJson.BLOCKS)) {
            if (Components.FORM.equals(block.path(BlockJson.TYPE).asText())) {
                // no target or null: asText(null) gives null for both
                final String target = block.path(BlockJson.DATA).path(Components.FIELD_TARGET).asText(null);
                targets.put(block.path(BlockJson.ID).asText(), target);
            }
        }
        return targets;
    }

    /**
     * Copies the draft to the published state. Only complete views go online (all required texts filled;
     * the easy-language view additionally needs its complete language); incomplete views are taken offline.
     */
    @WithTransaction
    public Uni<PageDto> publish(final UUID id) {
        return this.findPage(id)
                .call(this::refuseFormsWithoutTarget)
                .call(this::publishCompleteViews)
                .call(page -> this.snapshot(page, RevisionReason.PUBLISHED, AuditAction.PUBLISHED))
                .invoke(_ -> Log.infof("page %s published", id))
                .flatMap(this::toDto);
    }

    /**
     * A form on the page whose answers would go nowhere (no recipient, no endpoint — allowed while it is built) keeps the
     * page off the website: refused, naming the form. A further target chosen in the block has its own address.
     */
    private Uni<Void> refuseFormsWithoutTarget(final Page page) {
        final Set<UUID> forms = new HashSet<>();
        for (final JsonNode block : page.getContent().path(BlockJson.BLOCKS)) {
            final JsonNode data = block.path(BlockJson.DATA);
            // the content was checked when it was saved: a form named in a block is a valid id
            if (Components.FORM.equals(block.path(BlockJson.TYPE).asText()) && data.hasNonNull(Components.FIELD_FORM)
                    && !data.hasNonNull(Components.FIELD_TARGET)) {
                forms.add(UUID.fromString(data.get(Components.FIELD_FORM).asText()));
            }
        }
        final Uni<List<Form>> without = this.formRepository.listWithoutTargetAmong(forms);
        return without.invoke(found -> {
            if (!found.isEmpty()) {
                throw ApiErrors.badRequest("page.formWithoutTarget", Map.of("form", found.getFirst().getName()));
            }
        }).replaceWithVoid();
    }

    /** Every complete view goes online, the others go off it; none complete: refused. */
    private Uni<Void> publishCompleteViews(final Page page) {
        final Uni<Map<String, JsonNode>> altTexts = this.mediaRepository.altTexts();
        return altTexts.invoke(found -> this.publishViews(page, found)).replaceWithVoid();
    }

    private void publishViews(final Page page, final Map<String, JsonNode> altTexts) {
        final Set<String> complete = this.completeViews(page, altTexts);
        if (complete.isEmpty()) {
            throw ApiErrors.badRequest("page.incomplete");
        }
        for (final Map.Entry<String, PageTranslation> view : page.getTranslations().entrySet()) {
            if (complete.contains(view.getKey())) {
                view.getValue().publish();
            } else {
                view.getValue().unpublish();
            }
        }
        page.setPublishedContent(page.getContent().deepCopy());
        page.setPublishedAt(Instant.now());
        if (page.getType() == PageType.POST && page.getPostDate() == null) {
            page.setPostDate(this.siteClock.today());
        }
        page.setStatus(PageStatus.PUBLISHED);
    }

    /** The views with nothing missing — an easy-language view only if its base language is complete too and there. */
    private Set<String> completeViews(final Page page, final Map<String, JsonNode> altTexts) {
        final Map<String, List<MissingText>> missing = this.contentValidator.missing(page.getContent(), page.getTranslations().keySet(), altTexts);
        final Set<String> complete = new HashSet<>();
        for (final Map.Entry<String, List<MissingText>> view : missing.entrySet()) {
            final String base = Languages.base(view.getKey());
            final boolean baseComplete = missing.getOrDefault(base, List.of()).isEmpty() && page.getTranslations().containsKey(base);
            if (view.getValue().isEmpty() && baseComplete) {
                complete.add(view.getKey());
            }
        }
        return complete;
    }

    /** Takes the page off the public site; the draft stays. */
    @WithTransaction
    public Uni<PageDto> unpublish(final UUID id) {
        return this.findPage(id)
                .invoke(page -> {
                    page.getTranslations().values().forEach(PageTranslation::unpublish);
                    page.setPublishedContent(null);
                    page.setPublishedAt(null);
                    page.setStatus(PageStatus.DRAFT);
                })
                .call(page -> this.pageLabel(page).flatMap(label -> this.auditService.record(AuditAction.UNPUBLISHED, AuditEntity.PAGE, page.getId(), label)))
                .call(_ -> this.pageRepository.flush())
                .invoke(_ -> Log.infof("page %s unpublished", id))
                .flatMap(this::toDto);
    }

    @WithTransaction
    public Uni<Void> delete(final UUID id) {
        return this.findPage(id)
                .call(page -> this.pageLabel(page).flatMap(label -> this.auditService.record(AuditAction.DELETED, AuditEntity.PAGE, id, label)))
                // translations and revisions go along (ON DELETE in the database)
                .call(_ -> this.pageRepository.deleteRow(id))
                .invoke(_ -> Log.infof("page %s deleted", id))
                .replaceWithVoid();
    }

    /** Fails unless {@code view} is a language view of the page. */
    @WithTransaction
    public Uni<Void> requireView(final UUID id, final String view) {
        if (view == null || !view.matches(Languages.KEY_PATTERN)) {
            return Uni.createFrom().failure(ApiErrors.badRequest(INVALID_VIEW));
        }
        return this.findPage(id)
                .invoke(page -> {
                    if (!page.getTranslations().containsKey(view)) {
                        throw ApiErrors.badRequest(INVALID_VIEW);
                    }
                })
                .replaceWithVoid();
    }

    @WithTransaction
    public Uni<List<RevisionSummaryDto>> findRevisions(final UUID pageId) {
        return this.findPage(pageId)
                .flatMap(_ -> this.pageRevisionRepository.findByPage(pageId))
                .flatMap(revisions -> this.userNames(revisions)
                        .map(names -> revisions.stream().map(revision -> this.toRevisionSummaryDto(revision, names)).toList()));
    }

    @WithTransaction
    public Uni<RevisionDto> findRevision(final UUID pageId, final UUID revisionId) {
        return this.findRevisionOfPage(pageId, revisionId).map(this::toRevisionDto);
    }

    /**
     * The changes since publishing are dropped: the draft is again what the website shows — its blocks, the titles and descriptions of the
     * views online; views added since (not online yet) go too. A page not published, or without changes, stays as it is. The dropped state
     * stays in the versions (each save writes one), so it can be brought back.
     */
    @WithTransaction
    public Uni<PageDto> discard(final UUID id) {
        return this.findPage(id)
                .call(page -> {
                    if (!page.hasUnpublishedChanges()) {
                        return Uni.createFrom().voidItem();
                    }
                    backToPublished(page);
                    return this.snapshot(page, RevisionReason.RESTORED, AuditAction.RESTORED)
                            .invoke(() -> Log.infof("page %s: changes since publishing discarded", id));
                })
                .flatMap(this::toDto);
    }

    private static void backToPublished(final Page page) {
        page.setContent(page.getPublishedContent().deepCopy());
        page.getTranslations().values().removeIf(translation -> !translation.isPublished());
        page.getTranslations().values().forEach(PageTranslation::discard);
    }

    /** Puts an earlier state (texts of all language views + structure) back into the draft; publishing is a separate step. */
    @WithTransaction
    public Uni<PageDto> restore(final UUID pageId, final UUID revisionId) {
        return this.findRevisionOfPage(pageId, revisionId)
                .flatMap(revision -> {
                    final Page page = revision.getPage();
                    final Map<String, TranslationDto> translations = this.translationsFromJson(revision.getTranslations());
                    return this.checkTranslations(page.getType(), translations, page.getId(), page.getTranslations().keySet())
                            .map(languages -> {
                                // the revision itself counts as "stored", so blocks of unknown types are kept
                                final JsonNode content = this.contentValidator.validate(revision.getContent(),
                                        revision.getContent(), this.editableViews(languages, page));
                                this.applyTranslations(page, translations);
                                page.setContent(content);
                                return page;
                            });
                })
                .call(page -> this.snapshot(page, RevisionReason.RESTORED, AuditAction.RESTORED))
                .invoke(_ -> Log.infof("page %s restored from revision %s", pageId, revisionId))
                .flatMap(this::toDto);
    }

    private Uni<Page> findPage(final UUID id) {
        return this.pageRepository.findById(id).onItem().ifNull().failWith(NotFoundException::new);
    }

    private Uni<PageRevision> findRevisionOfPage(final UUID pageId, final UUID revisionId) {
        return this.pageRevisionRepository.findOfPage(pageId, revisionId).onItem().ifNull().failWith(NotFoundException::new);
    }

    /** Names of the authors, by id (removed people and the admin token have none). */
    private Uni<Map<UUID, String>> userNames(final List<PageRevision> revisions) {
        final Set<UUID> ids = revisions.stream().map(PageRevision::getUserId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return this.appUserRepository.namesById(ids);
    }

    /**
     * Language views must be switched on for the site; languages need a slug, easy-language variants must not
     * have one and need their language; slugs must be free and not reserved.
     *
     * @param existing views the page already has — they stay editable even if their language was switched off for
     *                 the site (they are just not published then); new views must be switched on
     */
    private Uni<SiteLanguages> checkTranslations(final PageType type, final Map<String, TranslationDto> translations,
                                                 final UUID excludeId, final Set<String> existing) {
        return this.siteSettingsService.languages()
                .invoke(languages -> this.checkTranslationRules(type, translations, languages, existing))
                .call(_ -> Multi.createFrom().iterable(translations.entrySet())
                        .filter(entry -> !Languages.isEasy(entry.getKey()))
                        .onItem().transformToUniAndConcatenate(entry ->
                                this.pageRepository.isSlugTaken(type, entry.getKey(), entry.getValue().slug(), excludeId))
                        .collect().asList()
                        .invoke(taken -> {
                            if (taken.contains(Boolean.TRUE)) {
                                throw ApiErrors.conflict("page.slugTaken");
                            }
                        }));
    }

    /** The rules of {@link #checkTranslations} without the database — also for the pages of an import, before anything is replaced. */
    public void checkTranslationRules(final PageType type, final Map<String, TranslationDto> translations,
                                      final SiteLanguages languages, final Set<String> existing) {
        for (final Map.Entry<String, TranslationDto> entry : translations.entrySet()) {
            final String language = entry.getKey();
            final String slug = entry.getValue().slug();
            if (!languages.allows(language) && !existing.contains(language)) {
                throw ApiErrors.badRequest("page.languageNotEnabled");
            }
            if (Languages.isEasy(language)) {
                if (slug != null) {
                    throw ApiErrors.badRequest("page.easySlugNotAllowed");
                }
                if (!translations.containsKey(Languages.base(language))) {
                    throw ApiErrors.badRequest("page.easyWithoutLanguage");
                }
                continue;
            }
            if (slug == null) {
                throw ApiErrors.badRequest("page.slugMissing");
            }
            if (type == PageType.PAGE && SitePaths.reservedForPages().contains(slug)) {
                throw ApiErrors.badRequest("page.slugReserved");
            }
        }
    }

    /** Views whose texts may appear in blocks: those of the site plus those the page already has. */
    private Set<String> editableViews(final SiteLanguages languages, final Page page) {
        final Set<String> views = new HashSet<>(languages.views());
        views.addAll(page.getTranslations().keySet());
        return views;
    }

    /** Replaces the draft texts; the published texts of existing views stay until the next publish. */
    private void applyTranslations(final Page page, final Map<String, TranslationDto> translations) {
        page.getTranslations().keySet().retainAll(translations.keySet());
        translations.forEach((language, dto) -> {
            final PageTranslation translation = page.getTranslations().computeIfAbsent(language, _ -> new PageTranslation());
            translation.setSlug(dto.slug());
            translation.setTitle(dto.title().strip());
            translation.setDescription(this.blankToNull(dto.description()));
        });
    }

    /**
     * Writes revision + audit event and flushes, so the returned version is the new one. A save that only continues
     * the revision of the last minutes is not logged again — autosave would fill the log.
     */
    private Uni<Void> snapshot(final Page page, final RevisionReason reason, final AuditAction action) {
        return this.pageRepository.flush()
                .chain(() -> this.currentUser.id().flatMap(userId -> this.writeRevision(page, reason, userId)))
                .call(started -> started
                        ? this.pageLabel(page).flatMap(label -> this.auditService.record(action, AuditEntity.PAGE, page.getId(), label))
                        : Uni.createFrom().voidItem())
                .call(() -> this.pageRepository.flush())
                .replaceWithVoid();
    }

    /** A save continues the person's SAVED revision of the last minutes; everything else starts a new one (→ true). */
    private Uni<Boolean> writeRevision(final Page page, final RevisionReason reason, final UUID userId) {
        if (reason != RevisionReason.SAVED) {
            return this.pageRevisionRepository.persist(PageRevision.of(page, reason, userId)).replaceWith(true);
        }
        return this.pageRevisionRepository.findNewest(page.getId()).flatMap(newest -> {
            if (newest != null && newest.takesSaveOf(userId, Instant.now(), SAVE_SESSION)) {
                newest.replaceWith(page);
                return Uni.createFrom().item(false);
            }
            return this.pageRevisionRepository.persist(PageRevision.of(page, reason, userId)).replaceWith(true);
        });
    }

    /** Title in the site's default language (else any) — the page's name in the log. */
    /** The title of the page in the default language (or any) — for the log and the mails. */
    public Uni<String> pageLabel(final Page page) {
        return this.siteSettingsService.find(SiteSettingsService.SITE)
                .map(site -> {
                    final PageTranslation own = page.getTranslations().get(this.siteSettingsService.toLanguages(site).defaultLanguage());
                    return own != null ? own.getTitle()
                            : page.getTranslations().values().stream().map(PageTranslation::getTitle).findFirst().orElse(null);
                });
    }

    private Map<String, TranslationDto> translationsFromJson(final JsonNode json) {
        final Map<String, TranslationDto> translations = new LinkedHashMap<>();
        json.properties().forEach(entry -> translations.put(entry.getKey(), new TranslationDto(
                entry.getValue().path(PageRevision.SLUG).textValue(),
                entry.getValue().path(PageRevision.TITLE).asText(),
                entry.getValue().path(PageRevision.DESCRIPTION).textValue())));
        return translations;
    }

    /** Given blocks, else those of the chosen template, else none. */
    private Uni<JsonNode> initialContent(final PageCreateDto dto, final Collection<String> views) {
        if (dto.content() != null) {
            return Uni.createFrom().item(dto.content());
        }
        if (dto.template() != null) {
            return this.pageTemplateService.contentFor(dto.template(), views);
        }
        return Uni.createFrom().item(this.emptyContent());
    }

    private JsonNode emptyContent() {
        return this.objectMapper.createObjectNode().set(BlockJson.BLOCKS, this.objectMapper.createArrayNode());
    }

    private String blankToNull(final String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

    private Map<String, TranslationDto> toTranslationDtos(final Page page) {
        final Map<String, TranslationDto> result = new TreeMap<>();
        page.getTranslations().forEach((language, translation) -> result.put(language,
                new TranslationDto(translation.getSlug(), translation.getTitle(), translation.getDescription())));
        return result;
    }

    private Map<String, ViewStateDto> toViewStates(final Page page, final Map<String, JsonNode> mediaAltTexts) {
        final Map<String, List<MissingText>> missing =
                this.contentValidator.missing(page.getContent(), page.getTranslations().keySet(), mediaAltTexts);
        final Map<String, ViewStateDto> views = new TreeMap<>();
        page.getTranslations().forEach((view, translation) -> views.put(view, new ViewStateDto(translation.isPublished(),
                missing.getOrDefault(view, List.of()).stream()
                        .map(text -> new MissingTextDto(text.blockId(), text.field()))
                        .toList())));
        return views;
    }

    /** The page with its missing texts — these depend on the media's alt texts, so those are loaded first. */
    private Uni<PageDto> toDto(final Page page) {
        return this.mediaRepository.altTexts().map(altTexts -> new PageDto(page.getId(), page.getType(), page.getStatus(),
                page.hasUnpublishedChanges(), this.toTranslationDtos(page), this.toViewStates(page, altTexts),
                page.getContent(), page.getPublishedAt(), page.getPostDate(), page.getDateModified(), page.getVersion()));
    }

    private PageSummaryDto toSummaryDto(final Page page, final Map<String, JsonNode> mediaAltTexts) {
        return new PageSummaryDto(page.getId(), page.getType(), page.getStatus(), page.hasUnpublishedChanges(),
                this.toTranslationDtos(page), this.toViewStates(page, mediaAltTexts), page.getPublishedAt(),
                page.getDateModified());
    }

    private RevisionSummaryDto toRevisionSummaryDto(final PageRevision revision, final Map<UUID, String> userNames) {
        final Map<String, String> titles = new TreeMap<>();
        revision.getTranslations().properties()
                .forEach(entry -> titles.put(entry.getKey(), entry.getValue().path(PageRevision.TITLE).asText()));
        return new RevisionSummaryDto(revision.getId(), revision.getReason(), titles, revision.getUserId(),
                revision.getUserId() == null ? null : userNames.get(revision.getUserId()),
                revision.getDateCreated(), revision.getDateModified());
    }

    private RevisionDto toRevisionDto(final PageRevision revision) {
        return new RevisionDto(revision.getId(), revision.getReason(), revision.getTranslations(), revision.getContent(),
                revision.getUserId(), revision.getDateCreated(), revision.getDateModified());
    }
}
