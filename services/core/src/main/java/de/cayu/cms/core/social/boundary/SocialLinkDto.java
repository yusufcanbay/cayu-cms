package de.cayu.cms.core.social.boundary;

/** A link to a profile of the website on a social media platform (ticket #28): the platform (a key of contracts/social.json) and the address — checked by SocialLinks. */
public record SocialLinkDto(String platform, String url) {
}
