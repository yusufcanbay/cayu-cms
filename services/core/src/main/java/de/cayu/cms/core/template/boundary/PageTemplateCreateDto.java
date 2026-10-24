package de.cayu.cms.core.template.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * "Save this page as a template": its current draft becomes a template with this name.
 */
public record PageTemplateCreateDto(
        @NotBlank @Size(max = 120) String name,
        @NotNull UUID pageId
) {
}
