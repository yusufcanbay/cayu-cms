package de.cayu.cms.core.navigation.boundary;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Menu entry: label per language view and either a page or a URL (exactly one). {@code sub}: belongs under the main
 * entry before it (main menu only, one level). {@code icon}: optional, a name from the website icon set.
 * {@code button}: shown as a button (a main entry of the main menu only), e.g. "Termin anfragen".
 */
public record MenuItemDto(
        @NotEmpty @Size(max = 20)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotBlank @Size(max = 100) String> labels,
        UUID pageId,
        @Size(max = 1000) String url,
        boolean sub,
        @Size(max = 40) String icon,
        boolean button
) {
}
