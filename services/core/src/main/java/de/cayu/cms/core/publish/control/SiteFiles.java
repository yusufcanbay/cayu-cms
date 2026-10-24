package de.cayu.cms.core.publish.control;

import java.nio.file.Path;
import java.util.Map;

/**
 * Everything one release of the website consists of (paths relative to the release): {@code generated} files
 * (HTML, CSS, sitemap …) as bytes, {@code media} as the stored file to take them from — media can be large
 * (videos), so they are never loaded into memory.
 */
public record SiteFiles(Map<String, byte[]> generated, Map<String, Path> media) {
}
