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
        boolean core,
        Map<String, FieldSchema> fields,
        Map<String, FieldSchema> options
) {

    public ComponentSchema {
        fields = fields != null ? fields : new LinkedHashMap<>();
        options = options != null ? options : new LinkedHashMap<>();
    }
}
