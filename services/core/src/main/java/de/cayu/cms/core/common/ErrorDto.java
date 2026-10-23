package de.cayu.cms.core.common;

/**
 * Error body for the admin API. {@code code} is a stable key the admin GUI translates via i18n.
 */
public record ErrorDto(String code) {
}
