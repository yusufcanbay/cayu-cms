package de.cayu.cms.core.setting.control;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.setting.boundary.CustomCssDto;
import de.cayu.cms.core.setting.entity.SiteSetting;

import static org.assertj.core.api.Assertions.assertThat;

/** The own CSS for experts (ticket #20): its rules (CustomCssRules) — size at the limit, control characters, forbidden words with their line — and what the website takes. */
class CustomCssTest {

    /** A character of two bytes in UTF-8: the limit counts bytes, not characters. */
    private static final String TWO_BYTES = "ä";
    private static final String RULE = "a { color: red; }\n";

    @Test
    void exactlyTheLimitIsTakenOneByteMoreIsNot() {
        final String atLimit = "a".repeat(CustomCssRules.MAX_BYTES);
        assertThat(CustomCssRules.problem(atLimit)).isNull();
        assertThat(CustomCssRules.problem(atLimit + "a")).isEqualTo(new CustomCssRules.Problem("customCss.tooLarge", 0, null));
        // half as many characters of two bytes are just as much
        assertThat(CustomCssRules.problem(TWO_BYTES.repeat(CustomCssRules.MAX_BYTES / 2))).isNull();
        assertThat(CustomCssRules.problem(TWO_BYTES.repeat(CustomCssRules.MAX_BYTES / 2) + "a").code()).isEqualTo("customCss.tooLarge");
    }

    @Test
    void forbiddenWordsAreFoundInAnyCaseWithTheirLine() {
        assertThat(CustomCssRules.problem(RULE + RULE + "body { background: URL(x.png); }")).isEqualTo(new CustomCssRules.Problem("customCss.forbidden", 3, "url("));
        assertThat(CustomCssRules.problem("@Import 'a.css';")).isEqualTo(new CustomCssRules.Problem("customCss.forbidden", 1, "@import"));
        assertThat(CustomCssRules.problem(RULE + "@font-face { font-family: x; }").line()).isEqualTo(2);
        assertThat(CustomCssRules.problem("a { background: image-set('x.png' 1x); }").word()).isEqualTo("image-set(");
        assertThat(CustomCssRules.problem("a { width: expression(1); }").word()).isEqualTo("expression(");
        // the first in the text is named, not the first in the list of words — also in the same line
        assertThat(CustomCssRules.problem("@import 'a';\na { background: url(x); }").word()).isEqualTo("@import");
        assertThat(CustomCssRules.problem("@import url(x);").word()).isEqualTo("@import");
        // only the function: a class or a word that merely contains the letters is fine
        assertThat(CustomCssRules.problem(".url-box { content: \"url\"; }")).isNull();
    }

    @Test
    void theLineCountsTheBreaksBeforeThePlaceNotAtIt() {
        assertThat(CustomCssRules.lineAt("a\nb", 0)).isEqualTo(1);
        // the break itself still belongs to the first line, the character after it to the second
        assertThat(CustomCssRules.lineAt("a\nb", 1)).isEqualTo(1);
        assertThat(CustomCssRules.lineAt("a\nb", 2)).isEqualTo(2);
    }

    @Test
    void controlCharactersAreRefusedTabsAndLineBreaksAreNot() {
        assertThat(CustomCssRules.problem(RULE + "a {\u0000}")).isEqualTo(new CustomCssRules.Problem("customCss.controlCharacter", 2, null));
        assertThat(CustomCssRules.problem("a {\n\tcolor: red;\n}")).isNull();
        // Windows line breaks are made \n before the check, so pasted CSS passes and keeps its lines
        final String windows = CustomCssRules.normalized("a {\r\n color: red;\r\n}\rb {}");
        assertThat(windows).isEqualTo("a {\n color: red;\n}\nb {}");
        assertThat(CustomCssRules.problem(windows)).isNull();
    }

    @Test
    void theWebsiteTakesItOnlyWhileSwitchedOnAndNotEmpty() {
        assertThat(CustomCss.active(null)).isNull();
        assertThat(CustomCss.active(this.setting(RULE, false))).isNull();
        assertThat(CustomCss.active(this.setting("  \n", true))).isNull();
        assertThat(CustomCss.active(this.setting(RULE, true))).isEqualTo(RULE);
        assertThat(CustomCss.toDto(null)).isEqualTo(new CustomCssDto("", false));
        assertThat(CustomCss.toDto(this.setting(RULE, false))).isEqualTo(new CustomCssDto(RULE, false));
    }

    private SiteSetting setting(final String css, final boolean active) {
        final ObjectNode value = JsonMapper.builder().build().createObjectNode().put("css", css).put("active", active);
        final SiteSetting setting = new SiteSetting();
        setting.setKey(CustomCss.KEY);
        setting.setValue(value);
        return setting;
    }
}
