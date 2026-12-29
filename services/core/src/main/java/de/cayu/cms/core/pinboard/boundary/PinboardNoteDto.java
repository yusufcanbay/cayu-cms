package de.cayu.cms.core.pinboard.boundary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.pinboard.entity.PinboardNoteStatus;

/**
 * A note of the pinboard. {@code visibleUntil}: its last day on the website, that day included; {@code imageId} and {@code link} null where it has none.
 * {@code id} and {@code postedAt} (when it was put up) are the server's: what a request says there does not count, only an import brings them along.
 * The names are part of the export (ExportPinboard) — renamed → raise its FORMAT_VERSION.
 */
public record PinboardNoteDto(
        UUID id,
        @NotNull LocalDate visibleUntil,
        @NotEmpty @Size(max = Languages.MAX_VIEWS) Map<@Pattern(regexp = Languages.KEY_PATTERN) String, @NotNull @Valid PinboardTextDto> texts,
        UUID imageId,
        @Size(max = TextRules.URL_LENGTH) String link,
        @NotNull PinboardNoteStatus status,
        Instant postedAt
) {
}
