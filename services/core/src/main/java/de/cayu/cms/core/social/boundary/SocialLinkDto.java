package de.cayu.cms.core.social.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import de.cayu.cms.core.social.control.SocialLinks;

/** A link to a profile of the website on a social media platform (ticket #28): the platform (a key of contracts/social.json) and the address. */
public record SocialLinkDto(
        @NotBlank @Size(max = SocialLinks.MAX_PLATFORM) String platform,
        @NotBlank @Size(max = SocialLinks.MAX_URL) String url
) {
}
