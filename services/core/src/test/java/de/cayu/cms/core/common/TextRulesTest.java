package de.cayu.cms.core.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shared rules for typed text — the examples of their comments.
 */
class TextRulesTest {

    @Test
    void uuidOnlyInItsUsualForm() {
        assertThat(TextRules.isUuid("0190f5c4-1234-7000-8000-000000000001")).isTrue();
        assertThat(TextRules.isUuid("0190F5C4-1234-7000-8000-000000000001")).isFalse();
        assertThat(TextRules.isUuid("1-2-3-4-5")).isFalse();
        assertThat(TextRules.isUuid("0190f5c4-1234-7000-8000-00000000000x")).isFalse();
        assertThat(TextRules.isUuid(null)).isFalse();
    }

    @Test
    void uuidOrNullForBrokenOrMissingIds() {
        assertThat(TextRules.uuidOrNull("0190f5c4-1234-7000-8000-000000000001")).isEqualTo(java.util.UUID.fromString("0190f5c4-1234-7000-8000-000000000001"));
        assertThat(TextRules.uuidOrNull("1-2-3-4-5")).isNull();
        assertThat(TextRules.uuidOrNull("")).isNull();
        assertThat(TextRules.uuidOrNull(null)).isNull();
    }

    @Test
    void slugFromAnyText() {
        assertThat(TextRules.slug("Schöne Grüße!", 80)).isEqualTo("schoene-gruesse");
        assertThat(TextRules.slug("Café Élysée", 80)).isEqualTo("cafe-elysee");
        assertThat(TextRules.slug("  --Mein Foto (1)-- ", 80)).isEqualTo("mein-foto-1");
        assertThat(TextRules.slug("!!!", 80)).isEmpty();
        // cut, and no "-" left at the end of the cut
        assertThat(TextRules.slug("abc def", 4)).isEqualTo("abc");
    }

    @Test
    void headingTags() {
        assertThat(TextRules.isHeadingTag("h1")).isTrue();
        assertThat(TextRules.isHeadingTag("h6")).isTrue();
        assertThat(TextRules.isHeadingTag("h7")).isFalse();
        assertThat(TextRules.isHeadingTag("hr")).isFalse();
        assertThat(TextRules.isHeadingTag("header")).isFalse();
        assertThat(TextRules.isHeadingTag(null)).isFalse();
    }

    @Test
    void trailingCharactersGo() {
        assertThat(TextRules.stripTrailing("https://x.de//", '/')).isEqualTo("https://x.de");
        assertThat(TextRules.stripTrailing("///", '/')).isEmpty();
        assertThat(TextRules.stripTrailing("x", '/')).isEqualTo("x");
    }

    @Test
    void rulesForTypedText() {
        assertThat("praxis@example.de").matches(TextRules.EMAIL);
        assertThat("praxis@localhost").doesNotMatch(TextRules.EMAIL);
        assertThat("+49 (0)30 / 123-45").matches(TextRules.PHONE);
        assertThat("555.123.4567").matches(TextRules.PHONE);
        assertThat("030 abc").doesNotMatch(TextRules.PHONE);
        assertThat("").matches(TextRules.PHONE_OR_EMPTY);
        assertThat("[[Name]]").doesNotMatch(TextRules.PLAIN_ONE_LINE);
        assertThat("Praxis\nBcc: x").doesNotMatch(TextRules.ONE_LINE);
        assertThat("#1a73e8").matches(TextRules.HEX_COLOR);
        assertThat("#fff").doesNotMatch(TextRules.HEX_COLOR);
        assertThat(TextRules.CONTROL_CHARACTERS.matcher("Zeile\nZeile\tTab").find()).isFalse();
        assertThat(TextRules.CONTROL_CHARACTERS.matcher("a\u0000b").find()).isTrue();
    }

    @Test
    void datesOfTheCalendarOnly() {
        assertThat(TextRules.isDate("2026-11-14")).isTrue();
        assertThat(TextRules.isDate("2026-02-30")).as("no such day").isFalse();
        assertThat(TextRules.isDate("14.11.2026")).isFalse();
    }

    @Test
    void strippedOrNullForEmptyText() {
        assertThat(TextRules.strippedOrNull(" Anna ")).isEqualTo("Anna");
        assertThat(TextRules.strippedOrNull("  ")).isNull();
        assertThat(TextRules.strippedOrNull("")).isNull();
        assertThat(TextRules.strippedOrNull(null)).isNull();
    }
}
