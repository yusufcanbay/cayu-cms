package de.cayu.cms.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Rules of the code that the compiler does not check. Reads the sources (Gradle runs the tests in services/core).
 */
class ArchitectureTest {

    private static final Path SOURCES = Path.of("src/main/java");

    private static List<Path> javaFiles() {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(file -> file.toString().endsWith(".java")).sorted().toList();
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static String read(final Path file) {
        try {
            return Files.readString(file);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Test
    void readsTheSources() {
        assertThat(javaFiles()).hasSizeGreaterThan(100);
    }

    /**
     * Sessions and transactions only by annotation on a named method ({@code @WithSession}, {@code @WithTransaction}) —
     * never opened inside the code with {@code Panache.withSession(...)}: where the database work happens stays visible,
     * and resources never touch the database themselves. A step that must work without a session in between (files,
     * passkey check, mail) gets its own annotated method.
     */
    @Test
    void noSessionOpenedInsideTheCode() {
        final List<String> found = javaFiles().stream()
                .filter(file -> read(file).contains("Panache.with"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("Panache.withSession/withTransaction instead of an annotated method").isEmpty();
    }

    /** Resources (boundary) go through services — never straight to a repository. */
    @Test
    void resourcesUseServicesNotRepositories() {
        final List<String> found = javaFiles().stream()
                .filter(file -> file.getFileName().toString().endsWith("Resource.java"))
                .filter(file -> read(file).contains("Repository"))
                .map(Path::toString)
                .toList();
        assertThat(found).as("resources using a repository").isEmpty();
    }

    /**
     * Regular expressions are hard to read: every Pattern constant has a comment right above it (what it lets through,
     * an example that passes and one that does not), every one written straight into the code
     * ({@code replaceAll("…")}, {@code regexp = "…"} …) a comment in the three lines before. Only a plain list of choices
     * ({@code "^(calm|vivid)$"}) explains itself.
     */
    @Test
    void everyRegularExpressionIsExplained() {
        final List<String> unexplained = new java.util.ArrayList<>();
        for (final Path file : javaFiles()) {
            final List<String> lines = read(file).lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                final String line = lines.get(i);
                if (line.contains("Pattern.compile(")) {
                    // the declaration may start on the line before ("… Pattern NAME =" ⏎ "Pattern.compile(…)")
                    final int declaration = line.contains("static final Pattern") || i == 0 ? i : i - 1;
                    if (!isCommentEnd(lines, declaration - 1)) {
                        unexplained.add(file.getFileName() + ":" + (i + 1));
                    }
                } else if (INLINE_REGEX.matcher(line).find() && !line.contains(".matcher(") && !CHOICES.matcher(line).find()
                        && !commentBefore(lines, i)) {
                    // ".matcher(…).replaceAll("…")" uses a named Pattern, the string is only what replaces
                    unexplained.add(file.getFileName() + ":" + (i + 1));
                }
            }
        }
        assertThat(unexplained).as("regular expressions without a comment").isEmpty();
    }

    /** A regular expression as a string in the code: {@code .replaceAll("}, {@code .matches("}, {@code .split("}, {@code regexp = "}. */
    private static final java.util.regex.Pattern INLINE_REGEX =
            java.util.regex.Pattern.compile("\\.(replaceAll|replaceFirst|matches|split)\\(\"|regexp = \"");
    /** A plain list of choices: {@code regexp = "^(a|b|c)$"} — letters and "|" only. */
    private static final java.util.regex.Pattern CHOICES = java.util.regex.Pattern.compile("regexp = \"\\^?\\(?[a-z|]+\\)?\\$?\"");

    private static boolean isCommentEnd(final List<String> lines, final int index) {
        if (index < 0) {
            return false;
        }
        final String line = lines.get(index).strip();
        return line.endsWith("*/") || line.startsWith("//");
    }

    private static boolean commentBefore(final List<String> lines, final int index) {
        if (lines.get(index).contains("//")) {
            return true;
        }
        for (int before = index - 1; before >= Math.max(0, index - 3); before--) {
            if (isCommentEnd(lines, before)) {
                return true;
            }
        }
        return false;
    }
}
