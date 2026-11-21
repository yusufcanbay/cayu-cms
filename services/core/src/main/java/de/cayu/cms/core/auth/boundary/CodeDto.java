package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The app code (or a recovery code) to confirm a protected action. */
public record CodeDto(@NotBlank @Size(max = 20) String code) {
}
