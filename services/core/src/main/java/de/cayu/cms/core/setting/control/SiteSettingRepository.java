package de.cayu.cms.core.setting.control;

import de.cayu.cms.core.setting.entity.SiteSetting;
import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class SiteSettingRepository implements PanacheRepositoryBase<SiteSetting, String> {
}
