package de.cayu.cms.core.template.boundary;

import java.util.List;

/**
 * A template for a new page. Built-in ones have a word as {@code id} and no {@code name} (the admin names them in its
 * language); own ones a UUID and the name given when saving. {@code blockTypes}: the components, in order.
 */
public record PageTemplateDto(String id, boolean builtIn, String name, List<String> blockTypes) {
}
