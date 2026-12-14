package de.cayu.cms.core.common;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The admin's languages come from contracts/lists.json; a language it does not have falls back to its first one. */
class AdminLanguagesTest {

    private static final String GERMAN = "de";
    private static final String ENGLISH = "en";

    private AdminLanguages languages() {
        final AdminLanguages languages = new AdminLanguages();
        languages.objectMapper = JsonMapper.builder().build();
        languages.load();
        return languages;
    }

    @Test
    void aLanguageOfTheAdminIsKeptAndAnyOtherFallsBackToTheFirst() {
        final AdminLanguages languages = this.languages();
        assertThat(languages.of(ENGLISH)).isEqualTo(ENGLISH);
        assertThat(languages.of(GERMAN)).isEqualTo(GERMAN);
        assertThat(languages.of("xx")).isEqualTo(GERMAN);
        assertThat(languages.of(null)).isEqualTo(GERMAN);
    }

    @Test
    void theNameInEnglishComesFromTheJdk() {
        final AdminLanguages languages = this.languages();
        assertThat(languages.nameInEnglish(GERMAN)).isEqualTo("German");
        assertThat(languages.nameInEnglish(ENGLISH)).isEqualTo("English");
        assertThat(languages.nameInEnglish("xx")).isEqualTo("German");
    }
}
