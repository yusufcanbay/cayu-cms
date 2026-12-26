package de.cayu.cms.core.social.control;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.audit.control.AuditService;
import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/** The website's links to its social media profiles (setting {@code "social"}, see {@link SocialLinks}) — the footer shows them. */
@ApplicationScoped
public class SocialService {

    public static final String KEY = "social";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AuditService auditService;

    /**
     * The whole list replaced (its order is the footer's), in the caller's transaction: when the footer is published — admins edit the links only there —
     * or a website is made from a template.
     */
    public Uni<List<SocialLinkDto>> replace(final List<SocialLinkDto> links) {
        final List<SocialLinkDto> checked = SocialLinks.checked(links);
        return this.siteSettingRepository.upsert(KEY, SocialLinks.stored(checked))
                .call(_ -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("social media links of the website saved: %d", checked.size()))
                .replaceWith(checked);
    }

    /** The links of a stored setting (none without it). */
    public static List<SocialLinkDto> links(final SiteSetting setting) {
        return SocialLinks.listOf(setting != null ? setting.getValue() : null);
    }
}
