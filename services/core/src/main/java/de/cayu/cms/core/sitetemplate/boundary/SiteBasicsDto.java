package de.cayu.cms.core.sitetemplate.boundary;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ContactField;
import de.cayu.cms.core.setting.boundary.SiteSettingsDto;

/**
 * What one types before a template is applied — it goes into its {@code [[…]]} at once: the name (also of the
 * website), the address, phone and the mail address the forms send to. Everything else is filled in later.
 */
public record SiteBasicsDto(
        @NotBlank @Size(max = SiteSettingsDto.MAX_NAME) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String name,
        @Size(max = AddressDto.MAX_STREET) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String street,
        @Size(max = AddressDto.MAX_POSTAL_CODE) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String postalCode,
        @Size(max = AddressDto.MAX_CITY) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String city,
        @Size(max = TextRules.PHONE_LENGTH) @Pattern(regexp = TextRules.PHONE_OR_EMPTY) String phone,
        @NotBlank @Size(max = TextRules.EMAIL_LENGTH) @Email @Pattern(regexp = TextRules.NO_SPACE) String email
) {

    /** What was typed for this field of the contact box. */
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
