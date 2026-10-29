package de.cayu.cms.core.sitetemplate.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * The format of a website template ({@code "format": "cayu-site-template", "version": n}) — templates are passed on and
 * loaded again later, also by a newer CaYu. A change of the format raises {@link #VERSION} and adds the step from the
 * one before to {@link #STEPS}; a template of an older version goes through every step up to now when it is read. One
 * of a newer version than this CaYu knows is refused (update CaYu first) — never read half.
 */
public final class TemplateFormat {

    public static final String FORMAT = "cayu-site-template";
    public static final int VERSION = 1;

    /** {@code STEPS.get(i)} turns version {@code i + 1} into {@code i + 2}. None yet. */
    private static final List<UnaryOperator<ObjectNode>> STEPS = List.of();

    private TemplateFormat() {
    }

    /** A template of a newer version than this CaYu reads, or no template at all. */
    public static final class UnknownFormatException extends IllegalStateException {

        private final boolean newer;

        UnknownFormatException(final String message, final boolean newer) {
            super(message);
            this.newer = newer;
        }

        /** Made by a newer CaYu — updating this one helps. */
        public boolean isNewer() {
            return this.newer;
        }
    }

    /** Marks a template as one of this version. */
    public static ObjectNode stamped(final ObjectNode template) {
        template.put("format", FORMAT);
        template.put("version", VERSION);
        return template;
    }

    /**
     * The template in the version of now: migrated step by step if it is older; one without a version counts as the
     * first. Works on a copy.
     */
    public static ObjectNode current(final JsonNode template) {
        if (!template.isObject()) {
            throw new UnknownFormatException("not a site template", false);
        }
        if (template.has("format") && !FORMAT.equals(template.path("format").asText())) {
            throw new UnknownFormatException("not a site template: " + template.path("format").asText(), false);
        }
        final int version = template.path("version").asInt(1);
        if (version > VERSION) {
            throw new UnknownFormatException("site template of version " + version + ", this CaYu reads up to " + VERSION, true);
        }
        if (version < 1) {
            throw new UnknownFormatException("site template of version " + version, false);
        }
        ObjectNode migrated = ((ObjectNode) template).deepCopy();
        for (int step = version; step < VERSION; step++) {
            migrated = STEPS.get(step - 1).apply(migrated);
        }
        return stamped(migrated);
    }
}
