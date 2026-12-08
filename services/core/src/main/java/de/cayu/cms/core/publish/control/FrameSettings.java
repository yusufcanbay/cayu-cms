package de.cayu.cms.core.publish.control;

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

/**
 * Whether the website writes its frame for other programs under the same domain (setting {@value #KEY}, SiteFrame): off unless switched on —
 * a website without such a program gets no files it does not need.
 */
@ApplicationScoped
public class FrameSettings {

    public static final String KEY = "frame";
    /** The name in the setting {@value #KEY}. */
    private static final String ENABLED = "enabled";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** Switched on in this setting (null: never set — off). */
    static boolean enabled(final SiteSetting setting) {
        return setting != null && setting.getValue().path(ENABLED).asBoolean(false);
    }

    @WithSession
    public Uni<Boolean> enabled() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(FrameSettings::enabled);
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
                .invoke(() -> Log.infof("frame for other programs: %s", enabled ? "on" : "off"))
                .replaceWith(enabled);
    }
}
