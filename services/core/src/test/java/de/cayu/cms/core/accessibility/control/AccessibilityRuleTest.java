package de.cayu.cms.core.accessibility.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.AdminLanguages;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every rule has its words: an explanation in the admin (German and English) and, if the statement names it, a text
 * there — a new rule without them would show the admin a bare key.
 */
class AccessibilityRuleTest {

    private static final Path ADMIN_TEXTS = Path.of("../admin-gui/src/lang");

    @Test
    void everyRuleIsExplainedInTheAdmin() throws IOException {
        for (final String language : AdminLanguages.listed(JsonMapper.builder().build())) {
            final String texts = Files.readString(ADMIN_TEXTS.resolve(language + ".js"));
            // the lines of "rules: { … }": "altMeaningless:       { title: '…', why: '…', better: '…' },"
            final List<String> explained = texts.substring(texts.indexOf("rules: {")).lines().skip(1)
                    .map(String::strip).takeWhile(line -> !line.startsWith("}"))
                    .filter(line -> line.contains("{ title:")).map(line -> line.substring(0, line.indexOf(':'))).toList();
            final List<String> keys = Arrays.stream(AccessibilityRule.values()).map(AccessibilityRule::key).toList();
            assertThat(explained).as("rules in %s.js", language).containsExactlyInAnyOrderElementsOf(keys);
        }
    }

    @Test
    void theStatementNamesExactlyItsBarriers() throws IOException {
        final JsonNode auto;
        try (InputStream in = AccessibilityRuleTest.class.getResourceAsStream("/accessibility-statement/de.json")) {
            auto = JsonMapper.builder().build().readTree(in).path("auto");
        }
        final List<String> written = new ArrayList<>();
        auto.propertyNames().iterator().forEachRemaining(written::add);
        final List<String> barriers = Arrays.stream(AccessibilityRule.values()).filter(AccessibilityRule::inStatement)
                .map(AccessibilityRule::key).toList();
        assertThat(written).containsExactlyInAnyOrderElementsOf(barriers);
        for (final String rule : barriers) {
            assertThat(auto.path(rule).path("title").asString()).as(rule).isNotBlank();
            assertThat(auto.path(rule).path("description").asString()).as(rule).isNotBlank();
        }
    }
}
