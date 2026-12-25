package de.cayu.cms.core.common;

import java.util.List;

/**
 * Language keys of content views. A key is a language ({@code "de"}, {@code "en"}, {@code "pt-BR"}) or its
 * easy-language variant ({@code "de-x-easy"} = Leichte Sprache, {@code "en-x-easy"} = Easy Read). The variant
 * is a valid BCP-47 private-use tag; its HTML {@code lang} stays the base language.
 */
public final class Languages {

    /**
     * Language (2 or 3 small letters), optional region ("-" and 2 capitals), optional easy-language suffix:
     * "de" ✓, "pt-BR" ✓, "de-x-easy" ✓, "DE" ✗, "de-de" ✗, "deutsch" ✗.
     */
    public static final String KEY_PATTERN = "^[a-z]{2,3}(-[A-Z]{2})?(-x-easy)?$";

    /** Like {@link #KEY_PATTERN}, but without the easy-language suffix (the languages of a site): "de" ✓, "de-x-easy" ✗. */
    public static final String LANGUAGE_PATTERN = "^[a-z]{2,3}(-[A-Z]{2})?$";

    /** At most this many languages of a website — more than CaYu has texts for ({@link #SUPPORTED}). */
    public static final int MAX_LANGUAGES = 10;

    /** At most this many language views of a text: each language and its easy-language variant. */
    public static final int MAX_VIEWS = 2 * MAX_LANGUAGES;

    private static final String EASY_SUFFIX = "-x-easy";

    /** German — the language of the accessibility statement and of the sign-language page. */
    public static final String GERMAN = "de";
    /** Languages with website texts ({@code messages/site_<language>.properties}) — only these can be switched on. */
    public static final List<String> SUPPORTED = List.of(GERMAN, "en", "tr", "fr", "es", "it", "pl");

    /** Languages with an easy-language variant: Leichte Sprache, Easy Read. */
    public static final List<String> EASY_SUPPORTED = List.of(GERMAN, "en");

    private Languages() {
    }

    public static boolean isEasy(final String key) {
        return key.endsWith(EASY_SUFFIX);
    }

    /** {@code "de-x-easy"} → {@code "de"}; a plain language is returned unchanged. */
    public static String base(final String key) {
        return isEasy(key) ? key.substring(0, key.length() - EASY_SUFFIX.length()) : key;
    }

    public static String easy(final String language) {
        return language + EASY_SUFFIX;
    }
}
