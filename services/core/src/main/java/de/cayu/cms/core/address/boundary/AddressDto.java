package de.cayu.cms.core.address.boundary;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ContactField;

/**
 * One address of the website, as the contact boxes show it — the limits of the fields of the contact box it once was (so what that held still fits),
 * each field may stay empty while it is typed. {@code pages}: the pages whose contact boxes show it (draft or online), only in answers; {@code main}:
 * it is the main address (the first — the footer shows it).
 */
public record AddressDto(
        UUID id,
        @Size(max = 200) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @Size(max = 200) @Pattern(regexp = TextRules.ONE_LINE) String street,
        @Size(max = 20) @Pattern(regexp = TextRules.ONE_LINE) String postalCode,
        @Size(max = 100) @Pattern(regexp = TextRules.ONE_LINE) String city,
        @Size(max = 30) @Pattern(regexp = TextRules.PHONE_OR_EMPTY) String phone,
        @Size(max = 254) @Pattern(regexp = TextRules.EMAIL_OR_EMPTY) String email,
        boolean main,
        List<UUID> pages
) {

    /** What was typed for this field. */
    public String value(final ContactField field) {
        return switch (field) {
            case NAME -> this.name;
            case STREET -> this.street;
            case POSTAL_CODE -> this.postalCode;
            case CITY -> this.city;
            case PHONE -> this.phone;
            case EMAIL -> this.email;
        };
    }
}
