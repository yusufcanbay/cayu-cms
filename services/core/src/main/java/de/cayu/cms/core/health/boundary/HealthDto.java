package de.cayu.cms.core.health.boundary;

import java.util.List;

/**
 * The state behind the website for the admin: all good ({@code up}), and each part (database, website, media, build, disk, backup, outside,
 * certificate) with the free space of its folder or disk ({@code freeBytes}, of {@code totalBytes}), when the website was last built
 * ({@code builtAt}), when the last backup was made ({@code backedUpAt}), until when the certificate is valid ({@code validUntil}) and, when down,
 * why ({@code problem}, HealthProblem). Backup, outside and certificate only on a server (HTTPS).
 */
public record HealthDto(boolean up, List<Part> parts) {

    public record Part(String name, boolean up, Long freeBytes, Long totalBytes, String builtAt, String backedUpAt, String validUntil, String problem) {

        /** A part that is fine, without details. */
        public static Part fine(final String name) {
            return new Part(name, true, null, null, null, null, null, null);
        }

        /** A part that is down, and why. */
        public static Part down(final String name, final String problem) {
            return new Part(name, false, null, null, null, null, null, problem);
        }
    }
}
