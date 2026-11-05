package de.cayu.cms.core.setting.boundary;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;

/**
 * One of the fixed choices of the design ({@link DesignDto}): sent, stored and used in the class names of the website as its name in small letters
 * ({@code HAMBURGER} → {@code "hamburger"}, {@code cayu-nav-hamburger}). An unknown key from the admin is a bad request (Jackson).
 */
public interface DesignChoice {

    String name();

    @JsonValue
    default String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * The choice in this field of a stored design or a website template, or the fallback when it is missing or unknown — a broken value must not stop
     * anything there.
     */
    static <E extends Enum<E> & DesignChoice> E read(final JsonNode json, final String field, final E fallback) {
        final String key = json.path(field).asText(null);
        for (final E choice : fallback.getDeclaringClass().getEnumConstants()) {
            if (choice.key().equals(key)) {
                return choice;
            }
        }
        return fallback;
    }
}
