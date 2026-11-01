package de.cayu.cms.core.common;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** Files that come with CaYu (component schemas, themes, templates). */
public final class Resources {

    private Resources() {
    }

    /** JSON from the class path; a missing or broken file fails — CaYu cannot work without it. */
    public static <T> T readJson(final ObjectMapper mapper, final String resource, final TypeReference<T> type) {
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
