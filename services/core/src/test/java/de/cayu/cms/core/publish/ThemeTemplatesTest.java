package de.cayu.cms.core.publish;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.publish.control.ThemeClasses;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every class of {@link ThemeClasses} in exactly the templates its {@code @Templates} names — read straight from the
 * files, so the message says which class is missing where. ThemeClassesTest checks the rendered blocks besides.
 */
class ThemeTemplatesTest {

    private static final Path THEME = Path.of("../themes/basis");

    @Test
    void everyClassIsWhereItsTemplatesSay() throws IOException {
        final List<String> problems = new ArrayList<>();
        for (final Field field : ThemeClasses.class.getFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) {
                continue;
            }
            final String themeClass = this.value(field);
            final ThemeClasses.Templates templates = field.getAnnotation(ThemeClasses.Templates.class);
            if (templates == null) {
                problems.add(field.getName() + " has no @Templates");
                continue;
            }
            final List<String> named = Arrays.asList(templates.value());
            for (final String template : named) {
                final Path file = THEME.resolve(template);
                if (!Files.exists(file)) {
                    problems.add(template + " (named for " + themeClass + ") does not exist");
                } else if (!this.writes(file, themeClass)) {
                    problems.add(themeClass + " is missing in " + template);
                }
            }
            for (final String template : this.templatesWriting(themeClass)) {
                if (!named.contains(template)) {
                    problems.add(themeClass + " is used in " + template + ", not named in @Templates of " + field.getName());
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    /** The counter-check: a whole class only, not the start of a longer one. */
    @Test
    void onlyWholeClassesCount() {
        assertThat(this.containsClass("class=\"cayu-button cayu-button--primary\"", "cayu-button")).isTrue();
        assertThat(this.containsClass("class=\"{#if x}cayu-hero__part--hidden {/if}cayu-button\"", "cayu-hero__part--hidden")).isTrue();
        assertThat(this.containsClass("class=\"cayu-button--primary\"", "cayu-button")).isFalse();
        assertThat(this.containsClass("class=\"cayu-button__label\"", "cayu-button")).isFalse();
        assertThat(this.containsClass("class=\"my-cayu-text\"", "cayu-text")).isFalse();
    }

    private String value(final Field field) {
        try {
            return (String) field.get(null);
        } catch (final IllegalAccessException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The HTML templates of the theme (not its CSS) that write the class, as "blocks/hero.html". */
    private List<String> templatesWriting(final String themeClass) throws IOException {
        try (Stream<Path> files = Files.walk(THEME)) {
            return files.filter(file -> file.toString().endsWith(".html")).filter(file -> this.writes(file, themeClass))
                    .map(file -> THEME.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }
    }

    private boolean writes(final Path file, final String themeClass) {
        try {
            return this.containsClass(Files.readString(file), themeClass);
        } catch (final IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** The class as a whole word: no letter, digit, "-" or "_" right before or after it. */
    private boolean containsClass(final String html, final String themeClass) {
        int from = html.indexOf(themeClass);
        while (from >= 0) {
            final int end = from + themeClass.length();
            final boolean startsHere = from == 0 || !this.partOfName(html.charAt(from - 1));
            final boolean endsHere = end == html.length() || !this.partOfName(html.charAt(end));
            if (startsHere && endsHere) {
                return true;
            }
            from = html.indexOf(themeClass, from + 1);
        }
        return false;
    }

    private boolean partOfName(final char character) {
        return Character.isLetterOrDigit(character) || character == '-' || character == '_';
    }
}
