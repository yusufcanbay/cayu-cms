package de.cayu.cms.core.footer.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.JsonFields;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.control.BlockJson;
import de.cayu.cms.core.content.control.PageContentValidator;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.footer.boundary.FooterDto;
import de.cayu.cms.core.footer.boundary.FooterStoredDto;
import de.cayu.cms.core.publish.control.SiteModelLoader;
import de.cayu.cms.core.setting.control.SiteLanguages;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.social.boundary.SocialLinkDto;
import de.cayu.cms.core.social.control.SocialLinks;
import de.cayu.cms.core.social.control.SocialService;

/**
 * The footer of every page (ticket #45), edited by admins in the editor: saved as a draft ({@link FooterJson#DRAFT}), online once published
 * ({@link FooterJson#PUBLISHED}). A website that never saved one shows the footer made from its footer menu, short text and social media links.
 */
@ApplicationScoped
public class FooterService {

    /** Most blocks of a footer — against huge requests; a footer of more columns is no footer any more. */
    public static final int MAX_BLOCKS = 12;
    private static final Set<String> FOOTER_KEYS = Set.of(BlockJson.BLOCKS, FooterJson.LEGAL, FooterJson.COLUMNS, FooterJson.TONE, FooterJson.SOCIAL);
    private static final Set<String> LEGAL_KEYS = Set.of(FooterJson.IMPRINT, FooterJson.PRIVACY, FooterJson.STATEMENT);
    private static final Set<String> SOCIAL_KEYS = Set.of(SocialLinks.PLATFORM, SocialLinks.URL);
    /** The footer is not of the shape {@code {"blocks": [...], "legal": {...}, "social": [...]}}. */
    private static final String INVALID = "footer.invalid";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    SiteModelLoader siteModelLoader;

    @Inject
    PageContentValidator pageContentValidator;

    @Inject
    PageRepository pageRepository;

    @Inject
    AuditService auditService;

    @Inject
    SocialService socialService;

    /** Both footers as stored — null where there is none yet — and the social media links online (setting "social"). */
    private record Stored(JsonNode draft, JsonNode published, ArrayNode social) {

        /**
         * A draft saved that differs from the footer online — its social media links too: compared with the setting, which the website shows, not with
         * the copy the published footer keeps of its draft.
         */
        boolean changed() {
            return this.draft != null && !withSocial(this.draft, this.social).equals(withSocial(withoutSocial(this.published), this.social));
        }
    }

    /** The footer being edited — the one made from the footer menu while none is saved — and whether it differs from the one online. */
    @WithSession
    public Uni<FooterDto> draft() {
        final Uni<Stored> stored = this.stored();
        return stored.flatMap(found -> {
            if (found.draft() != null) {
                return Uni.createFrom().item(new FooterDto(withSocial(found.draft(), found.social()), found.changed()));
            }
            return this.siteModelLoader.footerBefore(true).map(before -> new FooterDto(withSocial(before, found.social()), false));
        });
    }

    /**
     * Saves the draft, its blocks checked against the components of the footer and its legal pages against the pages. The first draft saved puts
     * the footer the website shows now online as it is, so the website keeps it until an admin publishes.
     */
    @WithTransaction
    public Uni<FooterDto> save(final JsonNode footer) {
        final Uni<ObjectNode> checked = this.checked(footer);
        return checked.flatMap(draft -> this.stored().flatMap(found -> this.firstOnline(found)
                .flatMap(published -> this.upsert(FooterJson.DRAFT, draft)
                        .invoke(() -> Log.infof("footer saved as draft: %d blocks", draft.path(BlockJson.BLOCKS).size()))
                        .map(_ -> new FooterDto(withSocial(draft, found.social()), new Stored(draft, published, found.social()).changed())))));
    }

    /** A footer as the editor sends it: blocks checked against the components of the footer, legal pages against the pages, social media links. */
    private Uni<ObjectNode> checked(final JsonNode footer) {
        if (footer == null || !footer.isObject() || JsonFields.hasOtherKeys(footer, FOOTER_KEYS)) {
            throw ApiErrors.badRequest(INVALID);
        }
        final JsonNode legal = footer.path(FooterJson.LEGAL);
        if (!legal.isMissingNode() && (!legal.isObject() || JsonFields.hasOtherKeys(legal, LEGAL_KEYS))) {
            throw ApiErrors.badRequest(INVALID);
        }
        final int columns = FooterColumns.checked(footer.path(FooterJson.COLUMNS), INVALID);
        final FooterTone tone = FooterTone.checked(footer.path(FooterJson.TONE), INVALID);
        final ArrayNode social = socialOf(footer.path(FooterJson.SOCIAL));
        return this.siteSettingsService.languages()
                .map(languages -> this.pageContentValidator.validateFooter(footer.get(BlockJson.BLOCKS), languages.views(), MAX_BLOCKS))
                .flatMap(blocks -> this.legalOf(legal).map(pages -> footerOf(blocks, pages, columns, tone, social)));
    }

    /** Draft and online footer exactly as stored — null where none was saved (the website then shows the one made from its footer menu) — and the links online. */
    @WithSession
    public Uni<FooterStoredDto> storedAsIs() {
        return this.stored().map(found -> new FooterStoredDto(found.draft(), found.published(), found.social()));
    }

    /**
     * Puts draft and online footer back as {@link #storedAsIs()} gave them — e.g. after tests that change the footer of the whole website. Each is
     * checked like a saved draft; null forgets it, so a website that never saved a footer shows the one made from its footer menu again. The social media
     * links online are put back where they are given.
     */
    @WithTransaction
    public Uni<Void> restore(final FooterStoredDto stored) {
        if (stored == null) {
            throw ApiErrors.badRequest(INVALID);
        }
        final ArrayNode social = socialOf(stored.social());
        final Uni<Void> published = this.putBack(FooterJson.PUBLISHED, stored.published());
        return published.chain(() -> this.putBack(FooterJson.DRAFT, stored.draft()))
                .chain(() -> this.socialOnline(social))
                .invoke(() -> Log.infof("footer put back: draft %s, online %s", stored.draft() != null, stored.published() != null));
    }

    private Uni<Void> putBack(final String key, final JsonNode footer) {
        if (footer == null || footer.isNull()) {
            return this.siteSettingRepository.deleteById(key).replaceWithVoid();
        }
        final Uni<ObjectNode> checked = this.checked(footer);
        return checked.flatMap(value -> this.upsert(key, value)).replaceWithVoid();
    }

    /**
     * The draft goes online. Refused while its legal notice or privacy policy is not chosen or not online — only a footer that was saved: one never
     * saved is the one online already. Nothing to do without a draft that differs.
     */
    @WithTransaction
    public Uni<FooterDto> publish() {
        final Uni<Stored> stored = this.stored();
        return stored.flatMap(found -> {
            if (!found.changed()) {
                return this.draft();
            }
            final JsonNode draft = found.draft();
            return this.refuseWithoutLegal(draft.path(FooterJson.LEGAL))
                    .flatMap(_ -> this.upsert(FooterJson.PUBLISHED, draft))
                    .call(_ -> this.socialOnline(draft.get(FooterJson.SOCIAL)))
                    .call(_ -> this.auditService.record(AuditAction.PUBLISHED, AuditEntity.SITE_SETTING, FooterJson.PUBLISHED))
                    .invoke(() -> Log.infof("footer published: %d blocks", draft.path(BlockJson.BLOCKS).size()))
                    .map(_ -> new FooterDto(withSocial(draft, found.social()), false));
        });
    }

    /**
     * Forgets the saved footer, draft and online: the website shows the footer made from its footer menu again — a site template brings that menu.
     */
    public Uni<Void> forget() {
        final Uni<Boolean> draft = this.siteSettingRepository.deleteById(FooterJson.DRAFT);
        return draft.chain(() -> this.siteSettingRepository.deleteById(FooterJson.PUBLISHED))
                .invoke(() -> Log.infof("footer forgotten: made from the footer menu again"))
                .replaceWithVoid();
    }

    /**
     * The footer of a website template (ticket #45) as the website's, draft and online: checked like a saved one — a template may come from
     * elsewhere (ZIP). Its legal pages are ids of {@code pages}, the pages the template made.
     */
    public Uni<Void> fromTemplate(final JsonNode footer, final Set<UUID> pages) {
        final Uni<SiteLanguages> languages = this.siteSettingsService.languages();
        return languages.map(found -> imported(footer, blocks -> this.pageContentValidator.validateFooter(blocks, found.views(), MAX_BLOCKS),
                        value -> pageOf(value, pages), INVALID))
                .flatMap(checked -> this.upsert(FooterJson.DRAFT, checked).chain(() -> this.upsert(FooterJson.PUBLISHED, checked))
                        .invoke(() -> Log.infof("footer taken from the site template: %d blocks", checked.path(BlockJson.BLOCKS).size())))
                .replaceWithVoid();
    }

    private static UUID pageOf(final String value, final Set<UUID> pages) {
        final UUID page = TextRules.uuidOrNull(value);
        if (page == null || !pages.contains(page)) {
            return null;
        }
        return page;
    }

    /**
     * The page of the accessibility statement becomes a legal page of a saved footer — draft and online alike: it is made by CaYu, not chosen in the
     * editor. False when no footer was saved yet (the statement then goes into the footer menu, from which that footer is made).
     */
    public Uni<Boolean> nameStatement(final UUID pageId) {
        final Uni<Stored> stored = this.stored();
        return stored.flatMap(found -> {
            if (found.draft() == null) {
                return Uni.createFrom().item(false);
            }
            final Uni<JsonNode> draft = this.upsert(FooterJson.DRAFT, withStatement(found.draft(), pageId));
            return draft.flatMap(_ -> {
                if (found.published() == null) {
                    return Uni.createFrom().item(true);
                }
                return this.upsert(FooterJson.PUBLISHED, withStatement(found.published(), pageId)).map(_ -> true);
            }).invoke(() -> Log.infof("accessibility statement %s linked from the footer", pageId));
        });
    }

    private static ObjectNode withStatement(final JsonNode footer, final UUID pageId) {
        final ObjectNode with = ((ObjectNode) footer).deepCopy();
        with.withObject(FooterJson.LEGAL).put(FooterJson.STATEMENT, pageId.toString());
        return with;
    }

    /**
     * Whether the footer — the draft or the one online — leads to this page: a link ({@code page:<id>}) or one of its legal pages. Asked before the
     * page is deleted, as for the pages linking to it.
     */
    @WithSession
    public Uni<Boolean> linksTo(final UUID pageId) {
        final String id = pageId.toString();
        return this.stored().map(found -> mentions(found.draft(), id) || mentions(found.published(), id));
    }

    private static boolean mentions(final JsonNode footer, final String id) {
        return footer != null && footer.toString().contains(id);
    }

    /** Whether the draft differs from the footer online (false without a draft). */
    @WithSession
    public Uni<Boolean> changed() {
        return this.stored().map(Stored::changed);
    }

    /** These social media links are what the website shows (setting "social"); null — a draft without any of its own — keeps those online. */
    private Uni<Void> socialOnline(final JsonNode social) {
        if (social == null) {
            return Uni.createFrom().voidItem();
        }
        return this.socialService.replace(SocialLinks.read(social)).replaceWithVoid();
    }

    /**
     * Social media links from elsewhere (a WordPress import, like its menus), online at once — only where the website has none yet, neither online nor
     * waiting in the draft: false then, nothing changed. A saved draft follows them, else publishing it would take them offline again.
     */
    @WithTransaction
    public Uni<Boolean> takeSocialIfNone(final List<SocialLinkDto> links) {
        final Uni<Stored> stored = this.stored();
        return stored.flatMap(found -> {
            final JsonNode shown = withSocial(found.draft(), found.social());
            final boolean waiting = shown != null && !shown.path(FooterJson.SOCIAL).isEmpty();
            if (waiting || !found.social().isEmpty()) {
                return Uni.createFrom().item(false);
            }
            return this.socialService.replace(links).flatMap(_ -> this.draftFollows(found.draft())).replaceWith(true);
        });
    }

    /** The draft without social media links of its own: it shows, and keeps when published, those online. */
    private Uni<Void> draftFollows(final JsonNode draft) {
        if (draft == null || !draft.has(FooterJson.SOCIAL)) {
            return Uni.createFrom().voidItem();
        }
        return this.upsert(FooterJson.DRAFT, withoutSocial(draft)).replaceWithVoid();
    }

    private Uni<Stored> stored() {
        // one after another: all queries share one database session, which takes no two at once
        final Uni<SiteSetting> draft = this.siteSettingRepository.findById(FooterJson.DRAFT);
        return draft.flatMap(saved -> this.siteSettingRepository.findById(FooterJson.PUBLISHED)
                .flatMap(online -> this.siteSettingRepository.findById(SocialService.KEY)
                        .map(social -> new Stored(valueOf(saved), valueOf(online), SocialLinks.written(SocialService.links(social))))));
    }

    /**
     * The social media links of a saved draft as they are stored — checked (a known platform, a web address, at most
     * {@link SocialLinks#MAX_LINKS}); null when the draft brings none: it then keeps those online.
     */
    private static ArrayNode socialOf(final JsonNode given) {
        if (given == null || given.isMissingNode() || given.isNull()) {
            return null;
        }
        if (!given.isArray()) {
            throw ApiErrors.badRequest(INVALID);
        }
        final List<SocialLinkDto> links = new ArrayList<>();
        for (final JsonNode link : given) {
            if (!link.isObject() || JsonFields.hasOtherKeys(link, SOCIAL_KEYS)) {
                throw ApiErrors.badRequest(INVALID);
            }
            links.add(new SocialLinkDto(link.path(SocialLinks.PLATFORM).asString(""), link.path(SocialLinks.URL).asString("")));
        }
        return SocialLinks.written(SocialLinks.checked(links));
    }

    /** The footer with social media links: its own, else {@code online} (null stays null). */
    private static JsonNode withSocial(final JsonNode footer, final ArrayNode online) {
        if (footer == null || footer.has(FooterJson.SOCIAL)) {
            return footer;
        }
        final ObjectNode with = ((ObjectNode) footer).deepCopy();
        with.set(FooterJson.SOCIAL, online);
        return with;
    }

    /** The footer without social media links of its own (null stays null). */
    private static JsonNode withoutSocial(final JsonNode footer) {
        if (footer == null || !footer.has(FooterJson.SOCIAL)) {
            return footer;
        }
        final ObjectNode without = ((ObjectNode) footer).deepCopy();
        without.remove(FooterJson.SOCIAL);
        return without;
    }

    /** The footer online — the one shown now put online as it is, if none was saved yet. */
    private Uni<JsonNode> firstOnline(final Stored found) {
        if (found.published() != null) {
            return Uni.createFrom().item(found.published());
        }
        final Uni<ObjectNode> before = this.siteModelLoader.footerBefore(false);
        return before.flatMap(footer -> this.upsert(FooterJson.PUBLISHED, footer)
                .invoke(() -> Log.infof("footer of the website put online as it is, before the first draft"))
                .map(_ -> (JsonNode) footer));
    }

    private Uni<JsonNode> upsert(final String key, final JsonNode value) {
        return this.siteSettingRepository.upsert(key, value)
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, key))
                .map(SiteSetting::getValue);
    }

    /** The legal pages chosen, each an existing page (or none). */
    private Uni<ObjectNode> legalOf(final JsonNode legal) {
        final ObjectNode pages = JsonNodeFactory.instance.objectNode();
        final Set<UUID> ids = new HashSet<>();
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final String value = legal.path(kind).asString("");
            if (value.isEmpty()) {
                continue;
            }
            final UUID id = TextRules.uuidOrNull(value);
            if (id == null) {
                throw ApiErrors.badRequest(INVALID);
            }
            ids.add(id);
            pages.put(kind, id.toString());
        }
        return this.pageRepository.countByIds(ids).map(count -> {
            if (count != ids.size()) {
                throw ApiErrors.badRequest("footer.legalPageUnknown");
            }
            return pages;
        });
    }

    /** Refused unless the legal notice and the privacy policy are chosen and online. */
    private Uni<Void> refuseWithoutLegal(final JsonNode legal) {
        final List<UUID> ids = new ArrayList<>();
        for (final String kind : List.of(FooterJson.IMPRINT, FooterJson.PRIVACY)) {
            final UUID id = TextRules.uuidOrNull(legal.path(kind).asString(""));
            if (id == null) {
                throw ApiErrors.conflict("footer.legalMissing");
            }
            ids.add(id);
        }
        // one after another: all queries share one database session, which takes no two at once
        final Uni<List<Page>> pages = Multi.createFrom().iterable(ids).onItem().transformToUniAndConcatenate(this.pageRepository::findById).collect().asList();
        return pages.invoke(found -> {
            if (found.stream().anyMatch(page -> page == null || page.getStatus() != PageStatus.PUBLISHED)) {
                throw ApiErrors.conflict("footer.legalNotOnline");
            }
        }).replaceWithVoid();
    }

    /**
     * A footer brought from elsewhere (an export, a website template), as it is stored: its blocks checked by {@code checked}, its legal pages only
     * those that are among {@code pages} ({@code pageOf}: the id a legal page has here, null when it is not), its social media links those that are
     * valid. Refused (by {@code invalid}) when it is not a footer.
     */
    public static ObjectNode imported(final JsonNode footer, final UnaryOperator<JsonNode> checked,
                                      final Function<String, UUID> pageOf, final String invalid) {
        if (footer == null || !footer.isObject()) {
            throw ApiErrors.badRequest(invalid);
        }
        final ObjectNode legal = JsonNodeFactory.instance.objectNode();
        for (final String kind : FooterJson.LEGAL_KINDS) {
            final UUID page = pageOf.apply(footer.path(FooterJson.LEGAL).path(kind).asString(""));
            if (page != null) {
                legal.put(kind, page.toString());
            }
        }
        ArrayNode social = null;
        if (footer.has(FooterJson.SOCIAL)) {
            social = SocialLinks.written(SocialLinks.read(footer.get(FooterJson.SOCIAL)));
        }
        final JsonNode blocks = checked.apply(footer.get(BlockJson.BLOCKS));
        final int columns = FooterColumns.checked(footer.path(FooterJson.COLUMNS), invalid);
        final FooterTone tone = FooterTone.checked(footer.path(FooterJson.TONE), invalid);
        return footerOf((ArrayNode) blocks, legal, columns, tone, social);
    }

    /**
     * {@code columns}: {@link FooterColumns#NONE} (as many as fit) is left out, {@code tone}: {@link FooterTone#LIGHT} is left out — so a footer saved
     * unchanged equals the one made before.
     */
    private static ObjectNode footerOf(final ArrayNode blocks, final ObjectNode legal, final int columns, final FooterTone tone, final ArrayNode social) {
        final ObjectNode footer = JsonNodeFactory.instance.objectNode();
        footer.set(BlockJson.BLOCKS, blocks);
        footer.set(FooterJson.LEGAL, legal);
        if (columns != FooterColumns.NONE) {
            footer.put(FooterJson.COLUMNS, columns);
        }
        if (tone != FooterTone.LIGHT) {
            footer.put(FooterJson.TONE, tone.key());
        }
        if (social != null) {
            footer.set(FooterJson.SOCIAL, social);
        }
        return footer;
    }

    private static JsonNode valueOf(final SiteSetting setting) {
        return setting != null ? setting.getValue() : null;
    }
}
