package de.cayu.cms.core.audit.entity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.ai.control.AiSettingsService;
import de.cayu.cms.core.mail.control.MailSettingsService;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.setting.control.SiteSettingsService;
import de.cayu.cms.core.sitetemplate.control.SiteLaunch;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every kind of log entry has its name in the admin (German and English) — else the log shows the bare key ("AccessibilityWords „de“"). Menus and settings are named by
 * their own name ({@code audit.names}), so every menu and every logged setting has one too.
 */
class AuditEntityTest {

    private static final Path ADMIN_TEXTS = Path.of("../admin-gui/src/lang");
    /** The settings whose changes are logged. */
    private static final List<String> LOGGED_SETTINGS = List.of(SiteSettingsService.SITE, SiteSettingsService.DESIGN, SiteSettingsService.HOME_PAGE, SiteLaunch.KEY,
            MailSettingsService.KEY, AiSettingsService.KEY);

    @Test
    void everyKindIsNamedInTheAdmin() throws IOException {
        final List<String> kinds = Arrays.stream(AuditEntity.values()).map(AuditEntity::key).toList();
        for (final String language : List.of("de", "en")) {
            assertThat(this.keysOf(language, "types:")).as("audit.types in %s.js", language).containsExactlyInAnyOrderElementsOf(kinds);
        }
    }

    @Test
    void everyMenuAndLoggedSettingHasItsName() throws IOException {
        final List<String> named = new ArrayList<>(LOGGED_SETTINGS);
        Arrays.stream(Menu.values()).map(Menu::name).forEach(named::add);
        for (final String language : List.of("de", "en")) {
            assertThat(this.keysOf(language, "names:")).as("audit.names in %s.js", language).containsAll(named);
        }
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
