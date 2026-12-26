package de.cayu.cms.core.common;

/** Why CaYu does not call an address someone typed in — each part of the admin says it in its own words (webhook, AI, sign-in). */
public enum AddressProblem {
    /** No usable web address. */
    INVALID,
    /** Plain http to a server on the internet. */
    HTTPS_NEEDED,
    /** The name does not exist. */
    UNKNOWN_HOST,
    /** It leads into the server's own network. */
    PRIVATE_NETWORK
}
