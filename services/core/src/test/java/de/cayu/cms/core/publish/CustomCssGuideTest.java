package de.cayu.cms.core.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The classes the guide of the own CSS promises (project_md/eigenes-css.md, docs/en/eigenes-css.md, section "Stabile Klassen" / "Stable
 * classes") are in the templates of the theme "basis" — renamed there without the guide, this turns red. Both guides list the same classes.
 */
class CustomCssGuideTest {

    private static final Path GERMAN = Path.of("../../project_md/eigenes-css.md");
    private static final Path ENGLISH = Path.of("../../docs/en/eigenes-css.md");
    private static final Path THEME = Path.of("../themes/basis");
    /** A class in backticks in a row of a table: "| `cayu-header` |" ✓ (group 1: cayu-header), "`--md-sys-color-primary`" ✗ (no class). */
    private static final Pattern CLASS = Pattern.compile("`(cayu-[a-z0-9_-]+)`");

    @Test
    void everyPromisedClassIsOnThePages() throws IOException {
        final Set<String> promised = this.promised(GERMAN, "## Stabile Klassen");
        final String templates = this.templates();
        assertThat(promised).isNotEmpty();
        for (final String name : promised) {
            // the whole name: "cayu-card" is not found in "cayu-card__image"; a rule in theme.css is not needed, own CSS works on what the page has
            final Pattern used = Pattern.compile("class=\"[^\"]*(?<![a-z0-9_-])" + Pattern.quote(name) + "(?![a-z0-9_-])");
            assertThat(used.matcher(templates).find()).as("class %s of the guide in a template", name).isTrue();
        }
    }

    @Test
    void bothLanguagesPromiseTheSame() throws IOException {
        assertThat(this.promised(ENGLISH, "## Stable classes")).isEqualTo(this.promised(GERMAN, "## Stabile Klassen"));
    }

    /** The classes in the section, up to the next heading of the same level. */
    private Set<String> promised(final Path guide, final String heading) throws IOException {
        final String text = Files.readString(guide, StandardCharsets.UTF_8);
        final int start = text.indexOf(heading);
        assertThat(start).as("section %s in %s", heading, guide).isNotNegative();
        final int end = text.indexOf("\n## ", start + heading.length());
        final String section = text.substring(start, end < 0 ? text.length() : end);
        final Set<String> names = new LinkedHashSet<>();
        final Matcher found = CLASS.matcher(section);
        // the name of the class
        final int name = 1;
        while (found.find()) {
            names.add(found.group(name));
        }
        return names;
    }

    /** All templates of "basis", in all its folders (layout, blocks, footer). */
    private String templates() throws IOException {
        try (Stream<Path> files = Files.walk(THEME)) {
            final StringBuilder all = new StringBuilder();
            for (final Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                all.append(Files.readString(file, StandardCharsets.UTF_8));
            }
            return all.toString();
        }
    }
}
