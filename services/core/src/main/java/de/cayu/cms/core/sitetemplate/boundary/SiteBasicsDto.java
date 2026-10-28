package de.cayu.cms.core.sitetemplate.boundary;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * What one types before a template is applied — it goes into its {@code [[…]]} at once: the name (also of the
 * website), the address, phone and the mail address the forms send to. Everything else is filled in later.
 */
public record SiteBasicsDto(
        @NotBlank @Size(max = 100) @Pattern(regexp = "^[^\\r\\n\\[\\]<>]*$") String name,
        @Size(max = 200) @Pattern(regexp = "^[^\\r\\n\\[\\]<>]*$") String street,
        @Size(max = 20) @Pattern(regexp = "^[^\\r\\n\\[\\]<>]*$") String postalCode,
        @Size(max = 100) @Pattern(regexp = "^[^\\r\\n\\[\\]<>]*$") String city,
        @Size(max = 30) @Pattern(regexp = "^(\\+?[0-9 ()/-]{3,30})?$") String phone,
        @NotBlank @Size(max = 254) @Email @Pattern(regexp = "^[^\\s]+$") String email
) {
}
