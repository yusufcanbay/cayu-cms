package de.cayu.cms.core.setting.control;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

import de.cayu.cms.core.common.TextRules;

/**
 * The rules of the own CSS for experts (ticket #20, CustomCss), pure: what it may not hold and where. They keep it to what CSS on this website can do
 * anyway: the Content-Security-Policy (Caddyfile) lets the website load images and fonts only from itself, so even a {@code url(…)} spelled with
 * escapes loads nothing from outside — the check says it early and clearly.
 */
public final class CustomCssRules {

    /** Most a stylesheet of one website should need (ticket #20: 20 KB); more is rather a whole theme, which belongs into services/themes. */
    public static final int MAX_BYTES = 20 * 1024;
    /** What loads something (a picture, a font, another stylesheet) or ran script in old browsers — the website loads nothing that is not its own. */
    private static final List<String> FORBIDDEN = List.of("url(", "image-set(", "@import", "@font-face", "expression(");

    /** A rule the CSS breaks: its error code, the line (from 1, 0: the whole text) and the forbidden word, if one. */
    public record Problem(String code, int line, String word) {
    }

    private CustomCssRules() {
    }

    /** Line breaks of Windows and old Macs as {@code \n}: pasted CSS keeps its lines, and a carriage return is no control character then. */
    public static String normalized(final String css) {
        return css.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** The first rule the CSS breaks, or null: too large, a control character, a forbidden word (in any case, the first in the text). */
    public static Problem problem(final String css) {
        if (css.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return new Problem("customCss.tooLarge", 0, null);
        }
        final Matcher control = TextRules.CONTROL_CHARACTERS.matcher(css);
        if (control.find()) {
            return new Problem("customCss.controlCharacter", lineAt(css, control.start()), null);
        }
        final String lower = css.toLowerCase(Locale.ROOT);
        String firstWord = null;
        int firstAt = lower.length();
        for (final String word : FORBIDDEN) {
            final int at = lower.indexOf(word);
            // "<" or "<=" is the same here (equivalent mutant): none of the words is the start of another, so no two are found at the same place
            if (at >= 0 && at < firstAt) {
                firstWord = word;
                firstAt = at;
            }
        }
        if (firstWord == null) {
            return null;
        }
        return new Problem("customCss.forbidden", lineAt(css, firstAt), firstWord);
    }

    /** The line (from 1) of a place in the text. */
    static int lineAt(final String text, final int index) {
        int line = 1;
        for (int i = 0; i < index; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
