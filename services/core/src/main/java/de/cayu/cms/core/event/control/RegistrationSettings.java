package de.cayu.cms.core.event.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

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
import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The settings of the registration for dates (setting {@value #KEY}): without the setting the defaults hold — deleted {@value #DEFAULT_KEEP_DAYS} days
 * after the date, no mail, everybody who may change a date sees its people, no privacy page. The people running the website decide how sensitive their
 * data is; CaYu only gives the choice.
 */
@ApplicationScoped
public class RegistrationSettings {

    public static final String KEY = "registration";
    /** Kept a month after the date: time for questions afterwards (who was there), then gone (GDPR: no longer than needed). */
    public static final int DEFAULT_KEEP_DAYS = 30;
    /** At least the day after; at most a year — as long as the log keeps names (AuditRetention). */
    static final int MIN_KEEP_DAYS = 1;
    static final int MAX_KEEP_DAYS = 365;
    /** The names in the setting {@value #KEY}. */
    private static final String KEEP_DAYS = "keepDays";
    private static final String NOTIFY_EMAIL = "notifyEmail";
    private static final String ADMINS_ONLY = "adminsOnly";
    private static final String PRIVACY_PAGE = "privacyPage";
    public static final RegistrationSettingsDto DEFAULTS = new RegistrationSettingsDto(DEFAULT_KEEP_DAYS, null, false, null);

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    @WithSession
    public Uni<RegistrationSettingsDto> get() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(RegistrationSettings::toDto);
    }

    @WithTransaction
    public Uni<RegistrationSettingsDto> save(final RegistrationSettingsDto given) {
        final RegistrationSettingsDto checked = checked(given);
        final Uni<Long> found = this.countPage(checked.privacyPage());
        return found
                .invoke(count -> {
                    if (checked.privacyPage() != null && count == 0) {
                        throw ApiErrors.badRequest("registration.pageUnknown");
                    }
                })
                .flatMap(_ -> this.store(checked))
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                .invoke(() -> Log.infof("registration settings: kept %d days, mail to the website %b, admins only %b, privacy page %s", checked.keepDays(),
                        checked.notifyEmail() != null, checked.adminsOnly(), checked.privacyPage()))
                .replaceWith(checked);
    }

    /** The privacy page no longer named when it is gone (the pages were replaced) — a page back under its id stays, and so does everything else set here. */
    @WithTransaction
    public Uni<Void> forgetMissingPage() {
        final Uni<RegistrationSettingsDto> stored = this.get();
        return stored.flatMap(found -> this.countPage(found.privacyPage()).flatMap(count -> {
            if (found.privacyPage() == null || count > 0) {
                return Uni.createFrom().voidItem();
            }
            Log.infof("registration settings: privacy page %s is gone, no longer named", found.privacyPage());
            return this.store(new RegistrationSettingsDto(found.keepDays(), found.notifyEmail(), found.adminsOnly(), null));
        }));
    }

    /** Trimmed and checked — a blank address is no mail. */
    static RegistrationSettingsDto checked(final RegistrationSettingsDto given) {
        if (given.keepDays() < MIN_KEEP_DAYS || given.keepDays() > MAX_KEEP_DAYS) {
            throw ApiErrors.badRequest("registration.keepDays");
        }
        String email = null;
        if (given.notifyEmail() != null && !given.notifyEmail().isBlank()) {
            email = given.notifyEmail().strip();
            if (email.length() > TextRules.EMAIL_LENGTH || !TextRules.EMAIL_PATTERN.matcher(email).matches()) {
                throw ApiErrors.badRequest("registration.email");
            }
        }
        return new RegistrationSettingsDto(given.keepDays(), email, given.adminsOnly(), given.privacyPage());
    }

    private Uni<Long> countPage(final UUID page) {
        if (page == null) {
            return Uni.createFrom().item(0L);
        }
        return this.pageRepository.countByIds(List.of(page));
    }

    private Uni<Void> store(final RegistrationSettingsDto checked) {
        if (checked.equals(DEFAULTS)) {
            return this.siteSettingRepository.deleteById(KEY).replaceWithVoid();
        }
        final ObjectNode value = this.objectMapper.createObjectNode().put(KEEP_DAYS, checked.keepDays()).put(ADMINS_ONLY, checked.adminsOnly());
        if (checked.notifyEmail() != null) {
            value.put(NOTIFY_EMAIL, checked.notifyEmail());
        }
        if (checked.privacyPage() != null) {
            value.put(PRIVACY_PAGE, checked.privacyPage().toString());
        }
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }

    /** The setting as stored (null: never set — the defaults). */
    public static RegistrationSettingsDto toDto(final SiteSetting setting) {
        if (setting == null) {
            return DEFAULTS;
        }
        final JsonNode value = setting.getValue();
        final String email = value.path(NOTIFY_EMAIL).asString("");
        final String page = value.path(PRIVACY_PAGE).asString("");
        return new RegistrationSettingsDto(value.path(KEEP_DAYS).asInt(DEFAULT_KEEP_DAYS), email.isEmpty() ? null : email,
                value.path(ADMINS_ONLY).asBoolean(false), page.isEmpty() ? null : TextRules.uuidOrNull(page));
    }
}
