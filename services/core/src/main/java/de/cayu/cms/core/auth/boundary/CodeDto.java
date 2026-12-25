package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The app code (or a recovery code) to confirm a protected action. */
public record CodeDto(@NotBlank @Size(max = CodeDto.MAX_CODE) String code) {

    /** Longest code as typed: the app code or a recovery code, with spaces or dashes. */
    public static final int MAX_CODE = 20;
}
