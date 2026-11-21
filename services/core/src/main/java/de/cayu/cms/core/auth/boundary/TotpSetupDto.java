package de.cayu.cms.core.auth.boundary;

/** For the authenticator app: the secret (to type in), the link and the QR code with the link (SVG). */
public record TotpSetupDto(String secret, String uri, String qrSvg) {
}
