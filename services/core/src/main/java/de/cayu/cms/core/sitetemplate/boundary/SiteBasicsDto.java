package de.cayu.cms.core.sitetemplate.boundary;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.common.TextRules;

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
        @NotBlank @Size(max = 254) @Email @Pattern(regexp = TextRules.NO_SPACE) String email
) {
}
