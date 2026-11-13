package de.cayu.cms.core.health.control;

import java.nio.file.Path;

import io.smallrye.config.ConfigMapping;

/** A small folder of the server for what scripts tell core — e.g. scripts/docker.sh backup touches {@code backup-done} there after each backup. */
@ConfigMapping(prefix = "cayu.state")
public interface StateConfig {

    Path dir();
}
