package de.cayu.cms.core.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The languages of the admin itself (not of the website): "adminLanguages" in contracts/lists.json, shared with the admin, which has a
 * lang/<code>.js for each. A language added there is known here too — no code decides between two by hand.
 */
@ApplicationScoped
public class AdminLanguages {

    private static final String LISTS = "contracts/lists.json";

    @Inject
    ObjectMapper objectMapper;

    private List<String> languages;

    /** lists.json — only the list of the admin's languages is read here, the other lists are skipped (whichever mapper reads it). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Lists(List<String> adminLanguages) {
    }

    @PostConstruct
    void load() {
        this.languages = listed(this.objectMapper);
    }

    /** The admin's languages as lists.json has them, the default first — also for code without CDI (tests going through every language file). */
    public static List<String> listed(final ObjectMapper objectMapper) {
        final Lists lists = Resources.readJson(objectMapper, LISTS, new TypeReference<>() {
        });
        return List.copyOf(lists.adminLanguages());
    }

    /** The language a request asks for, if the admin has it — else its first one, the default. */
    public String of(final String requested) {
        if (requested != null && this.languages.contains(requested)) {
            return requested;
        }
        return this.languages.getFirst();
    }

    /** Its name in English, for an instruction to an AI: "de" → "German", "fr" → "French" (from the JDK, like SiteTexts for the website). */
    public String nameInEnglish(final String requested) {
        final Locale language = Locale.forLanguageTag(this.of(requested));
        return language.getDisplayLanguage(Locale.ENGLISH);
    }
}
