package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithSession;
import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.setting.control.SiteSettingRepository;
import de.cayu.cms.core.setting.entity.SiteSetting;

/**
 * The own template this website belongs to (site setting {@code siteTemplate = {"key": …}}): it was saved as it, or
 * made from it. Saving again then offers to bring that template up to date instead of keeping one more.
 */
@ApplicationScoped
public class CurrentTemplate {

    static final String KEY = "siteTemplate";

    @Inject
    SiteSettingRepository siteSettingRepository;

    @Inject
    SiteTemplates siteTemplates;

    @Inject
    ObjectMapper objectMapper;

    /** The key of the website's own template, if it still exists. */
    @WithSession
    public Uni<Optional<String>> find() {
        final Uni<SiteSetting> setting = this.siteSettingRepository.findById(KEY);
        return setting.map(found -> Optional.ofNullable(found)
                .map(value -> value.getValue().path(TemplateJson.KEY).asText(null))
                .filter(key -> this.siteTemplates.isOwn(key) && this.siteTemplates.find(key).isPresent()));
    }

    /** Remembers the template (null: none — e.g. a website from a built-in one). In the caller's transaction or its own. */
    @WithTransaction
    public Uni<Void> remember(final String key) {
        final Uni<Boolean> deleted = this.siteSettingRepository.deleteById(KEY);
        if (key == null) {
            return deleted.replaceWithVoid();
        }
        final SiteSetting setting = new SiteSetting();
        setting.setKey(KEY);
        setting.setValue(this.objectMapper.createObjectNode().put(TemplateJson.KEY, key));
        return deleted.chain(() -> this.siteSettingRepository.persist(setting)).replaceWithVoid();
    }
}
