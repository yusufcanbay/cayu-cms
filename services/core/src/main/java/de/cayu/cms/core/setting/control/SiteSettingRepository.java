package de.cayu.cms.core.setting.control;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import io.smallrye.mutiny.Uni;

import de.cayu.cms.core.setting.entity.SiteSetting;

@ApplicationScoped
public class SiteSettingRepository implements PanacheRepositoryBase<SiteSetting, String> {

    /**
     * Sets the value of a setting, made if there is none yet — the one way settings are saved. Gives it back; whether a change is logged is up to the
     * caller (not every setting is).
     */
    public Uni<SiteSetting> upsert(final String key, final JsonNode value) {
        final Uni<SiteSetting> found = this.findById(key);
        return found.flatMap(existing -> {
            if (existing != null) {
                existing.setValue(value);
                return Uni.createFrom().item(existing);
            }
            final SiteSetting setting = new SiteSetting();
            setting.setKey(key);
            setting.setValue(value);
            return this.persist(setting);
        });
    }
}
