package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data contract of a component: content {@code fields} (block {@code data}) and design {@code options}
 * (block {@code options}, e.g. background, columns). {@code core} components must be supported by every theme. {@code place}: where it may stand —
 * the components of the footer are kept apart ({@link ComponentRegistry#findInFooter}), so a page never takes one and the footer no other.
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public record ComponentSchema(
        String type,
        Boolean core,
        String place,
        Map<String, FieldSchema> fields,
        Map<String, FieldSchema> options
) {

    /** Where a component may stand: on a page (the default) or in the footer of every page (ticket #45). */
    public static final String PAGE = "page";
    public static final String FOOTER = "footer";

    /** {@code core} left out is false — Jackson 3 refuses a missing {@code boolean}; {@code place} left out is {@link #PAGE}. */
    public ComponentSchema {
        core = Boolean.TRUE.equals(core);
        place = place != null ? place : PAGE;
        fields = fields != null ? fields : new LinkedHashMap<>();
        options = options != null ? options : new LinkedHashMap<>();
    }
}
