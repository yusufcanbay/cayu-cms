package de.cayu.cms.core.update.boundary;

import jakarta.validation.constraints.NotBlank;

/** The version a person wants now (Settings → Version → "Jetzt aktualisieren") — only the one the server offers is taken. */
public record UpdateRequest(@NotBlank String version) {
}
