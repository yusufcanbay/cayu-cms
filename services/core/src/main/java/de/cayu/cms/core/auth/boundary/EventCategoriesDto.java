package de.cayu.cms.core.auth.boundary;

import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.event.boundary.EventDto;

/** The categories of dates a person of the editorial team looks after (ticket #32); empty = all dates. */
public record EventCategoriesDto(@NotNull @Size(max = EventDto.MAX_CATEGORIES) Set<@NotNull UUID> categories) {
}
