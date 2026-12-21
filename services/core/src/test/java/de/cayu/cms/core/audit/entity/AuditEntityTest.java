package de.cayu.cms.core.audit.entity;

import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.address.control.AddressService;
import de.cayu.cms.core.ai.control.AiSettingsService;
import de.cayu.cms.core.auth.control.OidcSettingsService;
import de.cayu.cms.core.auth.control.SignInWays;
import de.cayu.cms.core.common.AdminLanguages;
import de.cayu.cms.core.country.control.CountryService;
import de.cayu.cms.core.event.control.RegistrationSettings;
import de.cayu.cms.core.export.control.ImportService;
import de.cayu.cms.core.footer.control.FooterJson;
import de.cayu.cms.core.footer.control.FooterService;
import de.cayu.cms.core.health.control.WarningSettings;
import de.cayu.cms.core.mail.control.MailSettingsService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.control.CustomCss;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;
import de.cayu.cms.core.social.control.SocialService;
import de.cayu.cms.core.version.control.ParkedSite;
import de.cayu.cms.core.publish.control.FrameSettings;
import de.cayu.cms.core.review.control.ReviewSettings;
import de.cayu.cms.core.version.control.SiteVersions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every kind of log entry has its name in the admin (German and English) — else the log shows the bare key ("AccessibilityWords „de“"). Menus and settings are named by
 * their own name ({@code audit.names}), so every menu and every logged setting has one too.
 */
class AuditEntityTest {

    private static final Path ADMIN_TEXTS = Path.of("../admin-gui/src/lang");
    private static final Path MAIN_CODE = Path.of("src/main/java");
    /** The classes that log changes of settings, with the settings they log. */
    private static final Map<String, List<String>> LOGGED_SETTINGS = Map.ofEntries(
            Map.entry(SiteSettingsService.class.getSimpleName(), List.of(SiteSettingsService.SITE, SiteSettingsService.DESIGN, SiteSettingsService.HOME_PAGE)),
            Map.entry(SiteLaunch.class.getSimpleName(), List.of(SiteLaunch.KEY)),
            Map.entry(MailSettingsService.class.getSimpleName(), List.of(MailSettingsService.KEY)),
            Map.entry(WarningSettings.class.getSimpleName(), List.of(WarningSettings.KEY)),
            Map.entry(AiSettingsService.class.getSimpleName(), List.of(AiSettingsService.KEY)),
            Map.entry(CountryService.class.getSimpleName(), List.of(CountryService.KEY)),
            Map.entry(AddressService.class.getSimpleName(), List.of(AddressService.KEY)),
            Map.entry(SocialService.class.getSimpleName(), List.of(SocialService.KEY)),
            Map.entry(ImportService.class.getSimpleName(), List.of(ImportService.LOGGED)),
            Map.entry(SiteVersions.class.getSimpleName(), List.of(ParkedSite.KEY)),
            Map.entry(ReviewSettings.class.getSimpleName(), List.of(ReviewSettings.KEY)),
            Map.entry(SignInWays.class.getSimpleName(), List.of(SignInWays.KEY)),
            Map.entry(OidcSettingsService.class.getSimpleName(), List.of(OidcSettingsService.KEY)),
            Map.entry(FrameSettings.class.getSimpleName(), List.of(FrameSettings.KEY)),
            Map.entry(CustomCss.class.getSimpleName(), List.of(CustomCss.KEY)),
            Map.entry(FooterService.class.getSimpleName(), List.of(FooterJson.DRAFT, FooterJson.PUBLISHED)),
            Map.entry(RegistrationSettings.class.getSimpleName(), List.of(RegistrationSettings.KEY)));

    @Test
    void everyKindIsNamedInTheAdmin() throws IOException {
        final List<String> kinds = Arrays.stream(AuditEntity.values()).map(AuditEntity::key).toList();
        for (final String language : AdminLanguages.listed(JsonMapper.builder().build())) {
            assertThat(this.keysOf(language, "types:")).as("audit.types in %s.js", language).containsExactlyInAnyOrderElementsOf(kinds);
        }
    }

    @Test
    void everyMenuAndLoggedSettingHasItsName() throws IOException {
        final List<String> named = new ArrayList<>();
        LOGGED_SETTINGS.values().forEach(named::addAll);
        Arrays.stream(Menu.values()).map(Menu::name).forEach(named::add);
        for (final String language : AdminLanguages.listed(JsonMapper.builder().build())) {
            assertThat(this.keysOf(language, "names:")).as("audit.names in %s.js", language).containsAll(named);
        }
    }

    /** A class that starts logging a setting must be in LOGGED_SETTINGS — else its setting has no name in the admin and nothing notices. */
    @Test
    void everyClassThatLogsASettingIsKnown() throws IOException {
        final List<String> logging;
        try (Stream<Path> files = Files.walk(MAIN_CODE)) {
            logging = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(this::logsASetting)
                    .map(file -> file.getFileName().toString().replace(".java", ""))
                    .toList();
        }
        assertThat(logging).as("classes logging AuditEntity.SITE_SETTING — add new ones with their keys to LOGGED_SETTINGS and audit.names")
                .containsExactlyInAnyOrderElementsOf(LOGGED_SETTINGS.keySet());
    }

    @Test
    void storedKeysAreReadBack() {
        final AuditEntity.Column column = new AuditEntity.Column();
        for (final AuditEntity kind : AuditEntity.values()) {
            assertThat(column.convertToEntityAttribute(column.convertToDatabaseColumn(kind))).isEqualTo(kind);
        }
        // an entry of a kind this CaYu does not know (yet) stays readable
        assertThat(column.convertToEntityAttribute("Unknown")).isNull();
    }

    private boolean logsASetting(final Path file) {
        try {
            return Files.readString(file).contains("AuditEntity.SITE_SETTING,");
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** The keys of one line of the audit texts: {@code types:    { Page: 'Seite', Media: 'Medium', … }} → Page, Media, … */
    private List<String> keysOf(final String language, final String line) throws IOException {
        final String texts = Files.readString(ADMIN_TEXTS.resolve(language + ".js"));
        final String audit = texts.substring(texts.indexOf("audit: {"));
        final String found = audit.lines().map(String::strip).filter(text -> text.startsWith(line)).findFirst().orElseThrow();
        final String inner = found.substring(found.indexOf('{') + 1, found.lastIndexOf('}'));
        final List<String> keys = new ArrayList<>();
        for (final String entry : inner.split("',")) {
            keys.add(entry.substring(0, entry.indexOf(':')).strip());
        }
        return keys;
    }
}
