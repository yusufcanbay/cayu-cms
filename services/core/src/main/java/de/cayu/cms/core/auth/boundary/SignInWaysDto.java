package de.cayu.cms.core.auth.boundary;

/**
 * How the signed-in person can sign in: number of passkeys and, if set up, password + code ({@code loginName}, how many recovery codes are
 * left). {@code password} is false and the two after it are empty otherwise.
 */
public record SignInWaysDto(long passkeys, boolean password, String loginName, long recoveryCodes) {
}
