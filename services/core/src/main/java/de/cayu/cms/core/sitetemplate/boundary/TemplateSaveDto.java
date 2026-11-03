package de.cayu.cms.core.sitetemplate.boundary;

import de.cayu.cms.core.common.TextRules;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The website saved as a template: under this name, with a short description for its tile. */
public record TemplateSaveDto(
        @NotBlank @Size(max = 80) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String name,
        @Size(max = 300) @Pattern(regexp = TextRules.PLAIN_TEXT) String description
) {
}
