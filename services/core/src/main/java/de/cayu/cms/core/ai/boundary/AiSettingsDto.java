package de.cayu.cms.core.ai.boundary;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.mail.control.SecretBox;

/**
 * The AI check as the admin sets it. {@code apiKey}: only sent, never handed out — null keeps the stored one, "" removes
 * it; {@code hasKey} says whether one is stored. {@code images}: whether the photos of a page go along (off by default).
 */
public record AiSettingsDto(
        Boolean enabled,
        @NotNull @Pattern(regexp = "ollama|mistral|openai|anthropic|custom") String provider,
        @Size(max = TextRules.URL_LENGTH) String url,
        @Size(max = AiSettingsDto.MAX_MODEL) String model,
        @Size(max = SecretBox.MAX_SECRET) String apiKey,
        Boolean hasKey,
        Boolean images) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public AiSettingsDto {
        enabled = Boolean.TRUE.equals(enabled);
        hasKey = Boolean.TRUE.equals(hasKey);
        images = Boolean.TRUE.equals(images);
    }

    /** Longest name of a model ("mistral-small-latest"). */
    public static final int MAX_MODEL = 100;
}
