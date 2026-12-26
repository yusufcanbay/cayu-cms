package de.cayu.cms.core.navigation.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.navigation.boundary.MenuItemDto;
import de.cayu.cms.core.navigation.entity.Menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** How large and deep a menu may be — main entries, all entries, footer links, levels: each exactly at its limit taken, one more refused. */
class MenuShapeTest {

    private static final String TOO_MANY_ITEMS = "menu.tooManyItems";

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    @Test
    void mainEntriesUpToTheLimit() {
        MenuService.checkShape(Menu.MAIN, entries(MenuService.MAX_MAIN_ENTRIES, 0));
        assertThat(refusal(Menu.MAIN, entries(MenuService.MAX_MAIN_ENTRIES + 1, 0))).isEqualTo("menu.tooManyMainEntries");
    }

    @Test
    void allEntriesOfTheMainMenuUpToTheLimit() {
        // one main entry, the rest below it: only the count of all entries can be the reason
        final int subEntries = MenuService.MAX_MAIN_MENU_ITEMS - 1;
        MenuService.checkShape(Menu.MAIN, entries(1, subEntries));
        assertThat(refusal(Menu.MAIN, entries(1, subEntries + 1))).isEqualTo(TOO_MANY_ITEMS);
    }

    @Test
    void footerLinksUpToTheLimit() {
        MenuService.checkShape(Menu.FOOTER, entries(MenuService.MAX_FOOTER_ITEMS, 0));
        assertThat(refusal(Menu.FOOTER, entries(MenuService.MAX_FOOTER_ITEMS + 1, 0))).isEqualTo(TOO_MANY_ITEMS);
    }

    @Test
    void levelsDownToTheDeepest() {
        assertThat(validator.validate(entry(MenuItemDto.DEEPEST))).isEmpty();
        assertThat(validator.validate(entry(MenuItemDto.DEEPEST + 1))).isNotEmpty();
    }

    /** From a template the levels come unchecked by the annotations: one below the deepest, or above the first, is refused here too. */
    @Test
    void levelsOutsideTheMenuAreRefusedWhenSaving() {
        final List<MenuItemDto> items = new ArrayList<>();
        for (int level = 0; level <= MenuItemDto.DEEPEST; level++) {
            items.add(entry(level));
        }
        MenuService.checkShape(Menu.MAIN, items);
        items.add(entry(MenuItemDto.DEEPEST + 1));
        assertThat(refusal(Menu.MAIN, items)).isEqualTo("menu.unknownLevel");
        assertThat(refusal(Menu.MAIN, List.of(entry(-1)))).isEqualTo("menu.unknownLevel");
    }

    private static String refusal(final Menu menu, final List<MenuItemDto> items) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> MenuService.checkShape(menu, items));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    /** Main entries, the last one with this many entries below it. */
    private static List<MenuItemDto> entries(final int mainEntries, final int subEntriesOfLast) {
        final List<MenuItemDto> items = new ArrayList<>();
        for (int main = 0; main < mainEntries; main++) {
            items.add(entry(0));
        }
        for (int sub = 0; sub < subEntriesOfLast; sub++) {
            items.add(entry(1));
        }
        return items;
    }

    private static MenuItemDto entry(final int level) {
        return new MenuItemDto(Map.of("de", "Eintrag"), null, "/eintrag/", level, null, false);
    }
}
