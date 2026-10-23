package de.cayu.cms.core.common;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Error body for the admin API. {@code code} is a stable key the admin GUI translates via i18n;
 * {@code details} (optional) point to the cause, e.g. {@code {"blockId": "b3", "field": "title"}}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorDto(String code, Map<String, String> details) {

    public ErrorDto(final String code) {
        this(code, null);
    }
}
