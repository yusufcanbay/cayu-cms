package de.cayu.cms.core.wordpress.boundary;

import java.util.Map;

/**
 * Something an import left out or changed, for the person importing: {@code kind} names it (ImportWarning, shared with the admin in
 * services/contracts/enums.json), {@code values} fill in its text in the admin's language ("name" → "gallery"; "page" → the title of the page it is
 * on, if any).
 */
public record ImportWarningDto(String kind, Map<String, String> values) {
}
