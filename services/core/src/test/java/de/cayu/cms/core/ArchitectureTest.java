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
}
