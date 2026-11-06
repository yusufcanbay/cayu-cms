package de.cayu.cms.core.health.boundary;

import java.util.List;

/**
 * The state behind the website for the admin: all good ({@code up}), and each part (database, website, media) with the free space of its folder and,
 * when down, why ({@code problem}: unreachable, notWritable, unreadable, almostFull).
 */
public record HealthDto(boolean up, List<Part> parts) {

    public record Part(String name, boolean up, Long freeBytes, String problem) {
    }
}
