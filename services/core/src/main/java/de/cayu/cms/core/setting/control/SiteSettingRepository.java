package de.cayu.cms.core.setting.control;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.reactive.panache.PanacheRepositoryBase;

import de.cayu.cms.core.setting.entity.SiteSetting;

@ApplicationScoped
public class SiteSettingRepository implements PanacheRepositoryBase<SiteSetting, String> {
}
