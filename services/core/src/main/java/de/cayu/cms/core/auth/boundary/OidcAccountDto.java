package de.cayu.cms.core.auth.boundary;

/**
 * Signing in over OIDC for the signed-in person ("Meine Anmeldung"): whether a provider is set up ({@code available}), what it is called and whether
 * the person is connected with it.
 */
public record OidcAccountDto(boolean available, String name, boolean connected) {
}
