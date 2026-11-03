package de.cayu.cms.core.media.control;

import java.nio.file.Path;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "cayu.media")
public interface MediaConfig {

    /** Folder of the uploaded originals, one file per medium named after its id. */
    Path dir();
}
