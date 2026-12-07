package de.cayu.cms.core.navigation.boundary;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;

/**
 * Menu entry: label per language view and either a page or a URL (exactly one). {@code level}: 0 = main entry, 1 = below
 * the main entry before it, 2 = below the entry of level 1 before it (main menu only; the footer is flat). The menu is a
 * flat list in order — simple for drag and drop — with the tree in the levels. {@code icon}: optional, a name from the
 * website icon set.
 * {@code button}: shown as a button (a main entry of the main menu only), e.g. "Termin anfragen".
 */
public record MenuItemDto(
        @NotEmpty @Size(max = 20)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotBlank @Size(max = MenuItemDto.MAX_LABEL) String> labels,
        UUID pageId,
        @Size(max = 1000) String url,
        @Min(0) @Max(MenuItemDto.DEEPEST) int level,
        @Size(max = 40) String icon,
        boolean button
) {

    /** Three levels: main entry, sub entry, and below that one more (shown as a second row of tabs on the website). */
    public static final int DEEPEST = 2;

    /** Longest label of an entry (characters) — a menu has little room. */
    public static final int MAX_LABEL = 100;
}
