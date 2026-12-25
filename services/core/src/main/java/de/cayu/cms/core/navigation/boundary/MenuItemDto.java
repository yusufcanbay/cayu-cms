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
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ComponentValidator;

/**
 * Menu entry: label per language view and either a page or a URL (exactly one). {@code level}: 0 = main entry, 1 = below
 * the main entry before it, 2 = below the entry of level 1 before it (main menu only; the footer is flat). The menu is a
 * flat list in order — simple for drag and drop — with the tree in the levels. {@code icon}: optional, a name from the
 * website icon set.
 * {@code button}: shown as a button (a main entry of the main menu only), e.g. "Termin anfragen".
 */
public record MenuItemDto(
        @NotEmpty @Size(max = Languages.MAX_VIEWS)
        Map<@NotNull @Pattern(regexp = Languages.KEY_PATTERN) String, @NotBlank @Size(max = MenuItemDto.MAX_LABEL) String> labels,
        UUID pageId,
        @Size(max = TextRules.URL_LENGTH) String url,
        @Min(0) @Max(MenuItemDto.DEEPEST) Integer level,
        @Size(max = ComponentValidator.ICON_LENGTH) String icon,
        Boolean button
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public MenuItemDto {
        level = level != null ? level : 0;
        button = Boolean.TRUE.equals(button);
    }


    /** Three levels: main entry, sub entry, and below that one more (shown as a second row of tabs on the website). */
    public static final int DEEPEST = 2;

    /** Longest label of an entry (characters) — a menu has little room. */
    public static final int MAX_LABEL = 100;
}
