package de.cayu.cms.core.common;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** Files that come with CaYu (component schemas, themes, templates). */
public final class Resources {

    /** Every field of the record in the file, none else, none empty: a field a script renamed, added or left out fails at once. */
    private static final ObjectMapper COMPLETE = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);

    private Resources() {
    }

    /** JSON from the class path; a missing or broken file fails — CaYu cannot work without it. */
    public static <T> T readJson(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
        return read(mapper, resource, mapper.getTypeFactory().constructType(type));
    }

    /**
     * A file a script of CaYu writes (check.json, site-icons.json) read into its record — exactly its fields, so a name changed on one side stops
     * CaYu at the start instead of leaving it without colours or icons.
     */
    public static <T> T readGenerated(final String resource, final Class<T> type) {
        return read(COMPLETE, resource, COMPLETE.constructType(type));
    }

    private static <T> T read(final ObjectMapper mapper, final String resource, final JavaType type) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
            }
            return mapper.readValue(in, type);
        } catch (final IOException exception) {
            throw new UncheckedIOException("cannot read " + resource, exception);
        }
    }
}
