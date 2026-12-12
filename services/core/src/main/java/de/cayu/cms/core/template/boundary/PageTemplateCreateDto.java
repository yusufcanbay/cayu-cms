package de.cayu.cms.core.template.boundary;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * "Save this page as a template": its current draft becomes a template with this name.
 */
public record PageTemplateCreateDto(
        @NotBlank @Size(max = PageTemplateCreateDto.MAX_NAME) String name,
        @NotNull UUID pageId
) {

    /** Longest name of a page template (characters) — a short title in the list of templates. */
    public static final int MAX_NAME = 120;
}
