package de.cayu.cms.core.auth.boundary;

import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The areas of a person of the editorial team: the pages at their top (each with its sub-pages); empty = the whole website. */
public record AreasDto(@NotNull @Size(max = AreasDto.MAX_AREAS) Set<@NotNull UUID> pages) {

    /** More areas than a small website has top menu items make no sense — a limit against huge requests. */
    public static final int MAX_AREAS = 100;
}
