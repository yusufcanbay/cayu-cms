package de.cayu.cms.core.common;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

/** Checks of JSON sent by the admin. */
public final class JsonFields {

    private JsonFields() {
    }

    /** Whether the object has a key outside {@code allowed} — then it is refused, nothing unknown is stored. */
    public static boolean hasOtherKeys(final JsonNode node, final Set<String> allowed) {
        return node.properties().stream().anyMatch(entry -> !allowed.contains(entry.getKey()));
    }
}
