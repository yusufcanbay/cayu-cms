package de.cayu.cms.core.export.control;

import java.util.List;

import de.cayu.cms.core.accessibility.control.AccessibilityWords;
import de.cayu.cms.core.accessibility.control.StatementService;
import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.setting.control.CustomCss;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.control.CurrentTemplate;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.social.control.SocialService;

/**
 * Which settings are content of the website — the only ones an export carries and an import brings. All others belong to the server or its people (mail
 * server, warnings, AI, sign-in, country, four-eyes principle, registrations …) and stay where they are. A list of what may go, not of what may not: a new
 * setting stays out of the file until somebody names it here.
 */
final class ContentSettings {

    /** Removed before an import, so that nothing of the old website is left where the export says nothing. */
    static final List<String> REPLACED = List.of(SiteSettingsService.HOME_PAGE, SiteSettingsService.SIGN_LANGUAGE, SiteSettingsService.DESIGN,
            AddressService.KEY, SocialService.KEY, StatementService.KEY, AccessibilityWords.KEY, SiteLaunch.KEY, CurrentTemplate.KEY, FooterJson.DRAFT,
            FooterJson.PUBLISHED);

    /** Content too, but never removed: a website always has its name and languages, and an older export says nothing about own CSS (then it stays). */
    private static final List<String> OVERWRITTEN = List.of(SiteSettingsService.SITE, CustomCss.KEY);

    private ContentSettings() {
    }

    /** Whether the setting is content: ✓ {@code design}, {@code footer}; ✗ {@code mail}, {@code warnings}. */
    static boolean contains(final String key) {
        return REPLACED.contains(key) || OVERWRITTEN.contains(key);
    }
}
