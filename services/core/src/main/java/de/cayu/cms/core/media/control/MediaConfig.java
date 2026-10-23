package de.cayu.cms.core.media.control;

import io.smallrye.config.ConfigMapping;

import java.nio.file.Path;

@ConfigMapping(prefix = "cayu.media")
public interface MediaConfig {

    /** Folder of the uploaded originals, one file per medium named after its id. */
    Path dir();
}
