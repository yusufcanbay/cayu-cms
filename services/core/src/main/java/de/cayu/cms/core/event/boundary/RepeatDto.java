package de.cayu.cms.core.event.boundary;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

import de.cayu.cms.core.event.entity.RepeatEvery;

/** A repeated date: every week or month, up to and including {@code until}. */
public record RepeatDto(@NotNull RepeatEvery every, @NotNull LocalDate until) {
}
