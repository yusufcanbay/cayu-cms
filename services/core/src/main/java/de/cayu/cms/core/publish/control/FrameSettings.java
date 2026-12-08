package de.cayu.cms.core.publish.control;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.common.ApiErrors;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.publish.boundary.FrameDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Whether the website writes its frame for other programs under the same domain (setting {@value #KEY}, SiteFrame), and which pages give the
 * legal texts such a program needs (SiteLegal): off unless switched on — a website without such a program gets no files it does not need.
 * The chosen pages stay when it is switched off.
 */
@ApplicationScoped
public class FrameSettings {

    public static final String KEY = "frame";
    /** The names in the setting {@value #KEY}. */
    private static final String ENABLED = "enabled";
    static final String TERMS = "terms";
    static final String WITHDRAWAL = "withdrawal";
    static final String PRIVACY = "privacy";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** Switched on in this setting (null: never set — off). */
    static boolean enabled(final SiteSetting setting) {
        return setting != null && setting.getValue().path(ENABLED).asBoolean(false);
    }

    /** The chosen legal pages by kind (terms, withdrawal, privacy — in this order), only when switched on. */
    static Map<String, String> legalPages(final SiteSetting setting) {
        final Map<String, String> pages = new LinkedHashMap<>();
        if (!enabled(setting)) {
            return pages;
        }
        for (final String kind : new String[] {TERMS, WITHDRAWAL, PRIVACY}) {
            final String page = setting.getValue().path(kind).asText("");
            if (!page.isEmpty()) {
                pages.put(kind, page);
            }
        }
        return pages;
    }

    @WithSession
    public Uni<FrameDto> get() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(FrameSettings::toDto);
    }

    @WithSession
    public Uni<Boolean> enabled() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(FrameSettings::enabled);
    }

    @WithTransaction
    public Uni<FrameDto> save(final FrameDto given) {
        final Set<UUID> pages = new HashSet<>();
        for (final UUID page : new UUID[] {given.terms(), given.withdrawal(), given.privacy()}) {
            if (page != null) {
                pages.add(page);
            }
        }
        final Uni<Long> found = this.countPages(pages);
        return found
                .invoke(count -> {
                    if (count != pages.size()) {
                        throw ApiErrors.badRequest("frame.pageUnknown");
                    }
                })
                .flatMap(_ -> this.store(given, pages.isEmpty()))
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("frame for other programs: %s, %d legal page(s)", given.enabled() ? "on" : "off", pages.size()))
                .replaceWith(given);
    }

    private Uni<Long> countPages(final Set<UUID> pages) {
        if (pages.isEmpty()) {
            return Uni.createFrom().item(0L);
        }
        return this.pageRepository.countByIds(pages);
    }

    private Uni<Void> store(final FrameDto given, final boolean noPages) {
        if (!given.enabled() && noPages) {
            return this.siteSettingRepository.deleteById(KEY).replaceWithVoid();
        }
        final ObjectNode value = this.objectMapper.createObjectNode().put(ENABLED, given.enabled());
        putPage(value, TERMS, given.terms());
        putPage(value, WITHDRAWAL, given.withdrawal());
        putPage(value, PRIVACY, given.privacy());
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }

    private static void putPage(final ObjectNode value, final String kind, final UUID page) {
        if (page != null) {
            value.put(kind, page.toString());
        }
    }

    private static FrameDto toDto(final SiteSetting setting) {
        if (setting == null) {
            return new FrameDto(false, null, null, null);
        }
        final JsonNode value = setting.getValue();
        return new FrameDto(enabled(setting), page(value, TERMS), page(value, WITHDRAWAL), page(value, PRIVACY));
    }

    /** A chosen page, null without one (or one that is no id). */
    private static UUID page(final JsonNode value, final String kind) {
        final String text = value.path(kind).asText("");
        if (text.isEmpty()) {
            return null;
        }
        return TextRules.uuidOrNull(text);
    }
}
