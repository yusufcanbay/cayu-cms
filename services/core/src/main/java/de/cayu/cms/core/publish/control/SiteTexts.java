package de.cayu.cms.core.publish.control;

import java.util.Locale;

import io.quarkus.qute.i18n.Localized;
import io.quarkus.qute.i18n.MessageBundles;

/**
 * Texts of the generated website needed in Java (URL segments, language names).
 */
public final class SiteTexts {

    private SiteTexts() {
    }

    /** Messages in the given language; falls back to the default bundle if the language has no file. */
    public static SiteMessages messages(final String language) {
        return bundle(SiteMessages.class, language);
    }

    /** The texts of the registration for dates in the given language (RegistrationMessages). */
    public static RegistrationMessages registration(final String language) {
        return bundle(RegistrationMessages.class, language);
    }

    /** The texts of the mails to the people running the website in the given language (MailMessages). */
    public static MailMessages mail(final String language) {
        return bundle(MailMessages.class, language);
    }

    private static <T> T bundle(final Class<T> type, final String language) {
        try {
            return MessageBundles.get(type, Localized.Literal.of(language));
        } catch (final RuntimeException _) {
            // no texts in this language (not translated yet): the default ones
            return MessageBundles.get(type);
        }
    }

    /** Name of a language in that language, e.g. {@code "de" → "Deutsch"}, {@code "en" → "English"} (from the JDK). */
    public static String languageName(final String language) {
        final Locale locale = Locale.forLanguageTag(language);
        final String name = locale.getDisplayLanguage(locale);
        if (name.isEmpty()) {
            return language;
        }
        return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }
}
