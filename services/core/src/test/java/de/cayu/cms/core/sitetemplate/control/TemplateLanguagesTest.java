package de.cayu.cms.core.sitetemplate.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A template in further languages: its texts kept where the website has its main language, only the main ones where it has another. */
class TemplateLanguagesTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final TemplateContent content = new TemplateContent();

    @Test
    void furtherLanguagesAreValidKeysBesideTheMainOne() throws Exception {
        final JsonNode template = this.objectMapper.readTree("""
                {"language": "de", "languages": ["en", "de", "de-x-easy", "../x", "fr"]}""");
        assertThat(this.content.otherLanguages(template)).containsExactly("en", "fr");
        assertThat(this.content.otherLanguages(this.objectMapper.readTree("{}"))).isEmpty();
    }

    @Test
    void aTextIsOneOrOnePerLanguage() throws Exception {
        final JsonNode one = this.objectMapper.readTree("\"Team\"");
        final JsonNode each = this.objectMapper.readTree("{\"de\": \"Unser Team\", \"en\": \"Our team\"}");
        assertThat(TemplateContent.text(one, "en")).isEqualTo("Team");
        assertThat(TemplateContent.text(each, "en")).isEqualTo("Our team");
        assertThat(TemplateContent.text(each, "fr")).isEmpty();
        assertThat(TemplateContent.text(null, "de")).isEmpty();
        // one text counts for the main language only
        assertThat(TemplateContent.texts(one, List.of("de", "en"))).isEqualTo(Map.of("de", "Team"));
        assertThat(TemplateContent.texts(each, List.of("de", "en"))).isEqualTo(Map.of("de", "Unser Team", "en", "Our team"));
    }

    @Test
    void anotherMainLanguageGetsOnlyTheMainTexts() throws Exception {
        final JsonNode blocks = this.objectMapper.readTree("""
                [{"data": {"heading": {"de": "Willkommen", "en": "Welcome", "de-x-easy": "Hallo"}, "image": "m1"}}]""");
        final JsonNode applied = this.content.inLanguage(blocks, "de", "fr", Set.of("en"));
        // the German text becomes the French one (to be translated); English is no language of this website, French has no easy language
        assertThat(applied.at("/0/data/heading").toString()).isEqualTo("{\"fr\":\"Willkommen\"}");
        assertThat(applied.at("/0/data/image").asString()).isEqualTo("m1");
    }

    @Test
    void theSameMainLanguageKeepsThemAll() throws Exception {
        final JsonNode blocks = this.objectMapper.readTree("[{\"data\": {\"heading\": {\"de\": \"Willkommen\", \"en\": \"Welcome\"}}}]");
        assertThat(this.content.inLanguage(blocks, "de", "de", Set.of("en")).at("/0/data/heading/en").asString()).isEqualTo("Welcome");
    }
}
