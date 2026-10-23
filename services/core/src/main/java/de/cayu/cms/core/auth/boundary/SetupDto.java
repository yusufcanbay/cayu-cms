package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** First admin: setup code from the server log and the person's name. */
public record SetupDto(@NotBlank @Size(max = 40) String code, @NotBlank @Size(max = 100) String name) {
}
