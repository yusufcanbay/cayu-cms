package de.cayu.cms.core.common;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

/** Files that come with CaYu (component schemas, themes, templates). */
public final class Resources {

    /**
     * Every field of the record in the file, none else, none empty: a field a script renamed, added or left out fails at once. Its own mapper on
     * purpose: the files are read in static fields (CustomPalette, SiteIcons) before any bean exists, and Quarkus' mapper is set up otherwise.
     */
    private static final ObjectMapper COMPLETE = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES)
            .build();

    /** In every folder of CaYu's own files: what lies there, in order. */
    private static final String INDEX = "index.json";

    private Resources() {
    }

    /** The list of what lies in a folder of CaYu — its {@code index.json}: the keys of the site templates, components, page templates, themes. */
    public static List<String> readIndex(final ObjectMapper mapper, final String directory) {
        return readJson(mapper, directory + INDEX, new TypeReference<>() {
        });
    }

    /** JSON from the class path; a missing or broken file fails — CaYu cannot work without it. Fields the type does not know are ignored. */
    public static <T> T readJson(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        return read(mapper.readerFor(type), resource);
    }

    /**
     * Like {@link #readJson}, for files people write by hand (theme.json, the schemas of the components): a field the type does not know — a typo
     * like {@code "bsae"} — stops CaYu at the start instead of being left out without a word. The same mapper, only read more strictly.
     */
    public static <T> T readStrict(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        return read(mapper.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES), resource);
    }

    /**
     * A file a script of CaYu writes (check.json, site-icons.json) read into its record — exactly its fields, so a name changed on one side stops
     * CaYu at the start instead of leaving it without colours or icons.
     */
    public static <T> T readGenerated(final String resource, final Class<T> type) {
        return read(COMPLETE.readerFor(type), resource);
    }

    private static <T> T read(final ObjectReader reader, final String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return reader.readValue(in);
        } catch (final IOException exception) {
            throw new UncheckedIOException("cannot read " + resource, exception);
        }
    }
}
