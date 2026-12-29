package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.TranslationDto;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.event.control.EventRepository;
import de.cayu.cms.core.pinboard.control.PinboardNoteRepository;
import de.cayu.cms.core.review.control.ReviewService;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * A website made from a template starts as drafts; one step puts every complete page online at once. Until then (site
 * setting "launch" = the ids of the template's legal notice and privacy policy) the pages list reminds of those two:
 * they are examples, the people of the website are responsible for them. Nothing waits for them — single pages can be
 * published any time, and once one is online the reminder is gone. Going online puts the drafts of the calendar online as well (TemplateCalendar).
 */
@ApplicationScoped
public class SiteLaunch {

    public static final String KEY = "launch";
    private static final Status NONE = new Status(false, List.of());
    /** The legal notice and privacy policy to remind of (ids), in the setting {@value #KEY}. */
    private static final String LEGAL_PAGES = "legal";

    @Inject
    EventRepository eventRepository;

    @Inject
    PinboardNoteRepository pinboardNoteRepository;

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageService pageService;

    @Inject
    ReviewService reviewService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    AuditService auditService;

    /** A legal page of a website that is not online yet, and whether it is filled in. */
    public record LegalPage(UUID id, String title, boolean complete) {
    }

    /** {@code pending}: not online yet; {@code legal}: the legal pages of the template, filled in or not. */
    public record Status(boolean pending, List<LegalPage> legal) {
    }

    /** How many pages went online, and those of them that had been handed in for review: who did hears of it once the website is made. */
    public record Launched(int published, List<ReviewService.Event> reviewed) {
    }

    /** One page of the launch: online or still a draft; {@code reviewed} is null if nobody had handed it in. */
    private record Outcome(boolean online, ReviewService.Event reviewed) {
    }

    /** After a template: remind of these pages until the website is online (in the transaction of the template). */
    public Uni<Void> waitFor(final List<UUID> legal) {
        final ArrayNode ids = this.objectMapper.createArrayNode();
        legal.forEach(id -> ids.add(id.toString()));
        final ObjectNode value = this.objectMapper.createObjectNode().set(LEGAL_PAGES, ids);
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }

    /** Not pending without a template, nor once a page is online (published by hand or by {@link #launch}). */
    @WithSession
    public Uni<Status> status() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.flatMap(found -> {
            if (found == null) {
                return Uni.createFrom().item(NONE);
            }
            final Uni<Long> online = this.pageRepository.countPublished();
            return online.flatMap(count -> count > 0 ? Uni.createFrom().item(NONE) : this.status(found.getValue()));
        });
    }

    /**
     * Puts every complete page online; one that still misses something stays a draft. The reminder goes last: fails the launch before (the database does
     * not answer), it is still there and going online can be tried again.
     */
    public Uni<Launched> launch() {
        return this.pageIds()
                .flatMap(this::publishComplete)
                .call(this::launched)
                .invoke(launched -> Log.infof("website launched: %d pages online", launched.published()));
    }

    /** No more reminder, the dates of the calendar and the notes of the pinboard online (those of the template came as drafts); the log keeps who put the website online. */
    @WithTransaction
    Uni<Void> launched() {
        final Uni<Boolean> deleted = this.siteSettingRepository.deleteById(KEY);
        return deleted
                .chain(() -> this.eventRepository.publishDrafts())
                .invoke(dates -> Log.infof("website launched: %d dates of the calendar online", dates))
                .chain(() -> this.pinboardNoteRepository.publishDrafts())
                .invoke(notes -> Log.infof("website launched: %d notes of the pinboard online", notes))
                .chain(() -> this.auditService.record(AuditAction.PUBLISHED, AuditEntity.SITE_SETTING, KEY));
    }

    /** All pages, by id — each is published in its own transaction afterwards. */
    @WithSession
    Uni<List<UUID>> pageIds() {
        return this.pageRepository.listAll().map(pages -> pages.stream().map(Page::getId).toList());
    }

    private Uni<Status> status(final JsonNode value) {
        final List<UUID> ids = this.ids(value);
        final Uni<SiteSettingsDto> site = this.siteSettingsService.getSite();
        return site.flatMap(found -> this.legalPages(ids, found.defaultLanguage()))
                .map(legal -> new Status(true, legal));
    }

    /** The legal pages one after another, in the main language; one deleted meanwhile is left out. */
    private Uni<List<LegalPage>> legalPages(final List<UUID> ids, final String language) {
        return Multi.createFrom().iterable(ids)
                .onItem().transformToUniAndConcatenate(id -> this.legalPage(id, language))
                .collect().asList()
                .map(found -> found.stream().filter(page -> page.id() != null).toList());
    }

    /** One legal page with its title and whether it is complete; gone: an empty one without id (left out). */
    private Uni<LegalPage> legalPage(final UUID id, final String language) {
        final Uni<PageDto> page = this.pageService.findById(id);
        return page.map(found -> new LegalPage(id, this.title(found, language), found.complete(language)))
                .onFailure(NotFoundException.class).recoverWithItem(new LegalPage(null, "", false));
    }

    /** The title in the language, empty without a text in it. */
    private String title(final PageDto page, final String language) {
        final TranslationDto translation = page.translations().get(language);
        return translation == null ? "" : translation.title();
    }

    /** One after another: each page in its own transaction. */
    private Uni<Launched> publishComplete(final List<UUID> pages) {
        final Uni<List<Outcome>> outcomes = Multi.createFrom().iterable(pages)
                .onItem().transformToUniAndConcatenate(this::publishIfComplete)
                .collect().asList();
        return outcomes.map(all -> {
            final int published = (int) all.stream().filter(Outcome::online).count();
            final List<ReviewService.Event> reviewed = all.stream().map(Outcome::reviewed).filter(Objects::nonNull).toList();
            return new Launched(published, reviewed);
        });
    }

    /**
     * A page online no longer waits for its review, as when it is published alone. One that still misses something (publishing it is refused) stays a
     * draft and waits on. Any other failure ends the launch.
     */
    private Uni<Outcome> publishIfComplete(final UUID id) {
        final Uni<Boolean> online = this.pageService.publish(id).map(_ -> true)
                .onFailure(ClientErrorException.class).recoverWithItem(() -> {
                    Log.infof("website launched: page %s stays a draft", id);
                    return false;
                });
        return online.flatMap(published -> {
            if (!published) {
                return Uni.createFrom().item(new Outcome(false, null));
            }
            return this.reviewService.published(id).map(reviewed -> new Outcome(true, reviewed));
        });
    }

    private List<UUID> ids(final JsonNode value) {
        final List<UUID> ids = new ArrayList<>();
        for (final JsonNode id : value.path(LEGAL_PAGES)) {
            final UUID page = TextRules.uuidOrNull(id.asString());
            if (page != null) {
                ids.add(page);
            }
        }
        return ids;
    }
}
