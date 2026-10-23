package de.cayu.cms.core.publish.control;

public class SiteGenerationException extends RuntimeException {

    public SiteGenerationException(final Throwable cause) {
        super("website could not be generated", cause);
    }
}
