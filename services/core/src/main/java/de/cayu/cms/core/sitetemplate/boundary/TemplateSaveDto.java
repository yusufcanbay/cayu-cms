package de.cayu.cms.core.sitetemplate.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

/** The website saved as a template: under this name, with a short description for its tile. */
public record TemplateSaveDto(
        @NotBlank @Size(max = TemplateSaveDto.MAX_NAME) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String name,
        @Size(max = TemplateSaveDto.MAX_DESCRIPTION) @Pattern(regexp = TextRules.PLAIN_TEXT) String description
) {

    /** Longest name of a website template (characters) — it is the title of a tile. */
    public static final int MAX_NAME = 80;

    /** Longest description of a template: two or three sentences on its tile. */
    public static final int MAX_DESCRIPTION = 300;
}
