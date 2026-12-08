package de.cayu.cms.core.review.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/** The switch of the four-eyes principle (ticket #8, setting {@value #KEY}): off unless it was switched on. */
@ApplicationScoped
public class ReviewSettings {

    public static final String KEY = "review";
    /** The name in the setting {@value #KEY}. */
    private static final String ENABLED = "enabled";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithSession
    public Uni<Boolean> enabled() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(found -> found != null && found.getValue().path(ENABLED).asBoolean(false));
    }

    @WithTransaction
    public Uni<Boolean> save(final boolean enabled) {
        final Uni<?> stored;
        if (enabled) {
            stored = this.siteSettingRepository.upsert(KEY, this.objectMapper.createObjectNode().put(ENABLED, true));
        } else {
            stored = this.siteSettingRepository.deleteById(KEY);
        }
        return stored
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("review: %s", enabled ? "on" : "off"))
                .replaceWith(enabled);
    }
}
