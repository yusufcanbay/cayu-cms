package de.cayu.cms.core.accessibility.boundary;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.content.boundary.PageConstraints;

/**
 * What the accessibility statement says that CaYu cannot know: which law of the country it follows ({@code jurisdiction},
 * the key of one in the country's {@code jurisdictions}: "federal", "berlin", "voluntary" …), who
 * is responsible, how far the website is accessible, the barriers known besides the automatic hints. Read only:
 * {@code created}, {@code reviewed} and {@code pageId} (the page made from it).
 */
public record StatementDto(
        @NotNull @Pattern(regexp = PageConstraints.SLUG) String jurisdiction,
        @NotBlank @Size(max = 200) @Pattern(regexp = TextRules.ONE_LINE) String organisation,
        @NotNull Status status,
        @Size(max = 200) @Pattern(regexp = TextRules.ONE_LINE) String contactName,
        @Size(max = 30) @Pattern(regexp = TextRules.PHONE_OR_EMPTY) String phone,
        @Size(max = 254) @Email @Pattern(regexp = TextRules.NO_SPACE_OR_EMPTY) String email,
        boolean school,
        @Size(max = 30) List<@NotNull @Valid BarrierDto> barriers,
        LocalDate created,
        LocalDate reviewed,
        UUID pageId
) {

    /** How far the website meets the requirements (the three options of the EU model). */
    public enum Status { FULL, PARTIAL, NONE }
}
