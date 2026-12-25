package de.cayu.cms.core.auth.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** First admin: setup code from the server log and the person's name. */
public record SetupDto(@NotBlank @Size(max = SetupDto.MAX_CODE) String code, @NotBlank @Size(max = UserCreateDto.MAX_NAME) String name) {

    /** Longest setup code as typed, with spaces or dashes. */
    public static final int MAX_CODE = 40;
}
