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
        @Size(max = AddressDto.MAX_NAME) @Pattern(regexp = TextRules.ONE_LINE) String name,
        @Size(max = AddressDto.MAX_STREET) @Pattern(regexp = TextRules.ONE_LINE) String street,
        @Size(max = AddressDto.MAX_POSTAL_CODE) @Pattern(regexp = TextRules.ONE_LINE) String postalCode,
        @Size(max = AddressDto.MAX_CITY) @Pattern(regexp = TextRules.ONE_LINE) String city,
        @Size(max = TextRules.PHONE_LENGTH) @Pattern(regexp = TextRules.PHONE_OR_EMPTY) String phone,
        @Size(max = TextRules.EMAIL_LENGTH) @Pattern(regexp = TextRules.EMAIL_OR_EMPTY) String email,
        Boolean main,
        List<UUID> pages
) {

    /** Left out of a request or file: false / 0, as before — Jackson 3 refuses a missing primitive, so these are wrappers, never null after this. */
    public AddressDto {
        main = Boolean.TRUE.equals(main);
    }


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

    /** Longest name above an address (characters). */
    public static final int MAX_NAME = 200;

    /** Longest street with its number and additions (characters). */
    public static final int MAX_STREET = 200;

    /** Longest postal code (characters) — any country, with spaces. */
    public static final int MAX_POSTAL_CODE = 20;

    /** Longest name of a city (characters). */
    public static final int MAX_CITY = 100;
}
