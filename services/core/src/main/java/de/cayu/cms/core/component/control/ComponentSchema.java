package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data contract of a component: content {@code fields} (block {@code data}) and design {@code options}
 * (block {@code options}, e.g. background, columns). {@code core} components must be supported by every theme.
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public record ComponentSchema(
        String type,
        Boolean core,
        Map<String, FieldSchema> fields,
        Map<String, FieldSchema> options
) {

    /** {@code core} left out is false — Jackson 3 refuses a missing {@code boolean}. */
    public ComponentSchema {
        core = Boolean.TRUE.equals(core);
        fields = fields != null ? fields : new LinkedHashMap<>();
        options = options != null ? options : new LinkedHashMap<>();
    }
}
