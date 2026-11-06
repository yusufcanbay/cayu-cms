package de.cayu.cms.core.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * Error body for the admin API. {@code code} is a stable key the admin GUI translates via i18n;
 * {@code details} (optional) point to the cause, e.g. {@code {"blockId": "b3", "field": "title"}}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorDto(String code, Map<String, String> details) {

    /** In {@code details}: the field the error is about — the admin points to it. */
    public static final String FIELD = "field";
    /** In {@code details}: the HTTP status a webhook or the AI service answered. */
    public static final String STATUS = "status";

    public ErrorDto(final String code) {
        this(code, null);
    }
}
