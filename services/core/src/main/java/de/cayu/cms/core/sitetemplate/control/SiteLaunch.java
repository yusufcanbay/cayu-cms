package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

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
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.boundary.PageDto;
import de.cayu.cms.core.content.boundary.ViewStateDto;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.control.PageService;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * A website made from a template goes online only once its legal notice and privacy policy are filled in — they are a
 * must in Germany. Until then (site setting "launch" = the ids of those pages) no other page can be published; then one
 * step puts every complete page online at once. The legal pages are only examples: whoever puts the website online
 * confirms being responsible for them — the log keeps who and when.
 */
@ApplicationScoped
public class SiteLaunch {

    public static final String KEY = "launch";
    /** The legal notice and privacy policy still to be checked (ids), in the setting {@value #KEY}. */
    private static final String LEGAL_PAGES = "legal";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    PageService pageService;

    @Inject
    SiteSettingsService siteSettingsService;

    @Inject
    ObjectMapper objectMapper;

    @Inject
    AuditService auditService;

    /** A legal page of a website that is not online yet, and whether it is filled in. */
    public record LegalPage(UUID id, String title, boolean complete) {
    }

    /** {@code pending}: not online yet; {@code ready}: every legal page is filled in. */
    public record Status(boolean pending, boolean ready, List<LegalPage> legal) {
    }

    /** After a template: wait for these pages (in the transaction of the template). */
    public Uni<Void> waitFor(final List<UUID> legal) {
        final ArrayNode ids = this.objectMapper.createArrayNode();
        legal.forEach(id -> ids.add(id.toString()));
        final SiteSetting setting = new SiteSetting();
        setting.setKey(KEY);
        setting.setValue(this.objectMapper.createObjectNode().set(LEGAL_PAGES, ids));
        return this.siteSettingRepository.deleteById(KEY)
                .chain(() -> this.siteSettingRepository.persist(setting))
                .replaceWithVoid();
    }

    @WithSession
    public Uni<Status> status() {
        return this.siteSettingRepository.findById(KEY)
                .flatMap(setting -> setting == null ? Uni.createFrom().item(new Status(false, false, List.of())) : this.status(setting.getValue()));
    }

    /**
     * Puts every complete page online — legal notice and privacy policy first; only when they are filled in (the person
     * confirmed being responsible for them, see the resource).
     */
    public Uni<Integer> launch() {
        return this.status().flatMap(status -> {
            if (!status.pending()) {
                return Uni.createFrom().item(0);
            }
            if (!status.ready()) {
                return Uni.createFrom().failure(ApiErrors.conflict("siteTemplate.legalMissing"));
            }
            final List<UUID> legal = status.legal().stream().map(LegalPage::id).toList();
            // the legal pages first (they must go online), then no more waiting, then every other complete page
            final Uni<Void> legalOnline = Multi.createFrom().iterable(legal)
                    .onItem().transformToUniAndConcatenate(id -> this.pageService.publish(id)).collect().last().replaceWithVoid();
            return legalOnline
                    .chain(this::launched)
                    .chain(this::pageIds)
                    .flatMap(ids -> this.publishComplete(ids.stream().filter(id -> !legal.contains(id)).toList()))
                    .map(others -> others + legal.size())
                    .invoke(published -> Log.infof("website launched: %d pages online", published));
        });
    }

    /** No more waiting; the log keeps who confirmed the legal pages. */
    @WithTransaction
    Uni<Void> launched() {
        final Uni<Boolean> deleted = this.siteSettingRepository.deleteById(KEY);
        return deleted.chain(() -> this.auditService.record(AuditAction.PUBLISHED, AuditEntity.SITE_SETTING, KEY));
    }

    /**
     * Whether a page may be published now: always without a pending launch — else only the legal pages themselves (so
     * nothing else is online before them).
     */
    @WithSession
    public Uni<Boolean> allows(final UUID pageId) {
        return this.siteSettingRepository.findById(KEY).flatMap(setting -> {
            if (setting == null || this.ids(setting.getValue()).contains(pageId)) {
                return Uni.createFrom().item(true);
            }
            // the legal pages were deleted: nothing to wait for any more
            return this.pageRepository.countByIds(this.ids(setting.getValue())).map(count -> count == 0);
        });
    }

    /** All pages, by id — each is published in its own transaction afterwards. */
    @WithSession
    Uni<List<UUID>> pageIds() {
        return this.pageRepository.listAll().map(pages -> pages.stream().map(Page::getId).toList());
    }

    private Uni<Status> status(final JsonNode value) {
        final List<UUID> ids = this.ids(value);
        return this.siteSettingsService.getSite().flatMap(site -> Multi.createFrom().iterable(ids)
                .onItem().transformToUniAndConcatenate(id -> this.pageService.findById(id)
                        .map(page -> new LegalPage(id, page.translations().get(site.defaultLanguage()) == null ? ""
                                : page.translations().get(site.defaultLanguage()).title(), this.complete(page, site.defaultLanguage())))
                        .onFailure().recoverWithItem(new LegalPage(null, "", false)))
                .collect().asList()
                .map(found -> found.stream().filter(page -> page.id() != null).toList())
                // the legal pages were deleted: nothing to wait for any more
                .map(legal -> legal.isEmpty() ? new Status(false, false, List.of())
                        : new Status(true, legal.stream().allMatch(LegalPage::complete), legal)));
    }

    private boolean complete(final PageDto page, final String language) {
        final ViewStateDto view = page.views() == null ? null : page.views().get(language);
        return view != null && view.missing().isEmpty();
    }

    /** One after another; a page that still misses something stays a draft. */
    private Uni<Integer> publishComplete(final List<UUID> pages) {
        return Multi.createFrom().iterable(pages)
                .onItem().transformToUniAndConcatenate(id -> this.pageService.publish(id).map(_ -> 1)
                        .onFailure().recoverWithItem(0))
                .collect().with(Collectors.summingInt(Integer::intValue));
    }

    private List<UUID> ids(final JsonNode value) {
        final List<UUID> ids = new ArrayList<>();
        for (final JsonNode id : value.path(LEGAL_PAGES)) {
            final UUID page = TextRules.uuidOrNull(id.asText());
            if (page != null) {
                ids.add(page);
            }
        }
        return ids;
    }
}
