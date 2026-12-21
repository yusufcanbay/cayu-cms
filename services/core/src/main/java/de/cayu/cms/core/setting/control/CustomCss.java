package de.cayu.cms.core.setting.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.util.Map;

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
import de.cayu.cms.core.setting.boundary.CustomCssDto;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * Own CSS for experts (ticket #20): written to {@code assets/custom.css} after the theme while switched on, so it can change every part of the
 * website — and the accessibility check no longer sees what it does. Setting {@value #KEY}, only there when someone wrote some; switched off it
 * stays stored. Checked when saved (CustomCssRules).
 */
@ApplicationScoped
public class CustomCss {

    public static final String KEY = "customCss";
    /** The names in the setting {@value #KEY}. */
    private static final String CSS = "css";
    private static final String ACTIVE = "active";
    /** The details of an error answer: the line and the forbidden word. */
    private static final String LINE = "line";
    private static final String WORD = "word";
    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    AuditService auditService;

    @Inject
    ObjectMapper objectMapper;

    /** The CSS the website takes from this setting: null when there is none, it is switched off or empty. */
    public static String active(final SiteSetting setting) {
        if (setting == null || !setting.getValue().path(ACTIVE).asBoolean(false)) {
            return null;
        }
        final String css = setting.getValue().path(CSS).asString("");
        if (css.isBlank()) {
            return null;
        }
        return css;
    }

    /** A CSS that breaks a rule as the answer 400 with the code, the line and the word — the admin shows them by the field. */
    static void check(final String css) {
        final CustomCssRules.Problem problem = CustomCssRules.problem(css);
        if (problem == null) {
            return;
        }
        if (problem.word() == null) {
            throw ApiErrors.badRequest(problem.code(), Map.of(LINE, String.valueOf(problem.line())));
        }
        throw ApiErrors.badRequest(problem.code(), Map.of(LINE, String.valueOf(problem.line()), WORD, problem.word()));
    }

    /** The stored value as it is kept in a setting (also for an import, after CustomCssRules.problem). */
    public ObjectNode stored(final CustomCssDto given) {
        return this.objectMapper.createObjectNode().put(CSS, given.css()).put(ACTIVE, given.active());
    }

    public static CustomCssDto toDto(final SiteSetting setting) {
        if (setting == null) {
            return new CustomCssDto("", false);
        }
        return new CustomCssDto(setting.getValue().path(CSS).asString(""), setting.getValue().path(ACTIVE).asBoolean(false));
    }

    @WithSession
    public Uni<CustomCssDto> get() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(CustomCss::toDto);
    }

    @WithTransaction
    public Uni<CustomCssDto> save(final CustomCssDto given) {
        final CustomCssDto cleaned = new CustomCssDto(CustomCssRules.normalized(given.css()), given.active());
        check(cleaned.css());
        return this.store(cleaned)
                .call(() -> this.auditService.record(AuditAction.UPDATED, AuditEntity.SITE_SETTING, KEY))
                // the CSS itself is not logged: what someone writes there is theirs
                .invoke(() -> Log.infof("custom css: %s, %d characters", cleaned.active() ? "on" : "off", cleaned.css().length()))
                .replaceWith(cleaned);
    }

    private Uni<Void> store(final CustomCssDto given) {
        if (!given.active() && given.css().isBlank()) {
            return this.siteSettingRepository.deleteById(KEY).replaceWithVoid();
        }
        final ObjectNode value = this.stored(given);
        return this.siteSettingRepository.upsert(KEY, value).replaceWithVoid();
    }
}
