package de.cayu.cms.core.sitetemplate.boundary;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.component.control.ContactField;

/**
 * What one types before a template is applied — it goes into its {@code [[…]]} at once: the name (also of the
 * website), the address, phone and the mail address the forms send to. Everything else is filled in later.
 */
public record SiteBasicsDto(
        @NotBlank @Size(max = 100) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String name,
        @Size(max = 200) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String street,
        @Size(max = 20) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String postalCode,
        @Size(max = 100) @Pattern(regexp = TextRules.PLAIN_ONE_LINE) String city,
        @Size(max = 30) @Pattern(regexp = TextRules.PHONE_OR_EMPTY) String phone,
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
