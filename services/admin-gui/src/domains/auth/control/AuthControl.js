import { get, post, remove } from '../../../shared/services/Action.js';
import { me } from '../../../shared/session.js';

/** The area of the person (ticket #34): whole, or the pages they may change. */
export const loadArea   = ()               => get('/api/admin/area').then(response => response.data);
export const loadMe     = ()               => get('/api/auth/me').then(response => response.data);
export const loadStatus = ()               => get('/api/auth/status').then(response => response.data);
export const setup      = (code, name)     => post('/api/auth/setup', { code, name }).then(response => response.data);
export const loadInvite = (token)          => get(`/api/auth/invite/${encodeURIComponent(token)}`).then(response => response.data);
export const logout     = ()               => post('/api/auth/logout');

/* global WebAuthn — from /q/webauthn/webauthn.js (served by core, loaded in index.html) */

/** Creates a passkey on this device for the person of the invitation and signs in. */
export async function registerPasskey(token, invite) {
    const credential = await new WebAuthn().registerClientSteps({ username: invite.username, displayName: invite.name });
    await post(`/api/auth/register?token=${encodeURIComponent(token)}`, credential);
}

/** Signs in with a passkey of this device (the device offers the matching ones). */
export async function signIn() {
    const assertion = await new WebAuthn().loginClientSteps({});
    await post('/api/auth/login', assertion);
}

/** Confirms with a passkey of the signed-in person (for protected actions, holds 15 minutes). */
export async function confirmWithPasskey() {
    const assertion = await new WebAuthn().loginClientSteps({ username: me().id });
    await post('/api/auth/confirm', assertion);
}

/** Whether protected actions would ask for the passkey right now. */
export const loadConfirmed = () => get('/api/auth/confirm').then(response => response.data.confirmed);

export const loadMyPasskeys    = ()   => get('/api/admin/account/passkeys').then(response => response.data);
export const removeMyPasskey   = (id) => remove(`/api/admin/account/passkeys/${encodeURIComponent(id)}`);
export const loadPasskeysOf    = (userId) => get(`/api/admin/users/${userId}/passkeys`).then(response => response.data);
export const removePasskeyOf   = (userId, id) => remove(`/api/admin/users/${userId}/passkeys/${encodeURIComponent(id)}`);

/** Ends the sessions of the signed-in person on all other devices; this one stays signed in. */
export const signOutOthers     = () => post('/api/admin/account/sign-out-others');

/** Another device for the signed-in person: the browser asks where to keep the passkey. Needs a confirmation first. */
export async function addPasskey() {
    const person = me();
    const credential = await new WebAuthn().registerClientSteps({ username: person.id, displayName: person.name });
    return post('/api/admin/account/passkeys', credential).then(response => response.data);
}

/* Without a passkey (e.g. Linux): login name, password and a code from an authenticator app. */

/** A new secret for the app of the invited person: { secret, uri, qrSvg } — nothing is stored before the setup. */
export const loadTotp          = (token) => get(`/api/auth/invite/${encodeURIComponent(token)}/totp`).then(response => response.data);
/** Sets up password + code and signs in; returns the recovery codes (shown once). */
export const registerPassword  = (token, data) => post(`/api/auth/register-password?token=${encodeURIComponent(token)}`, data)
    .then(response => response.data.recoveryCodes);
export const signInWithPassword = (data) => post('/api/auth/password-login', data);
/** Confirms a protected action with the app code (or a recovery code) instead of a passkey. */
export const confirmWithCode   = (code) => post('/api/auth/confirm-code', { code });
/** { passkeys, password, loginName, recoveryCodes } of the signed-in person. */
export const loadSignInWays    = () => get('/api/admin/account/sign-in-ways').then(response => response.data);
/** New recovery codes, the old ones are void. Needs a confirmation first. */
export const newRecoveryCodes  = () => post('/api/admin/account/recovery-codes').then(response => response.data.recoveryCodes);
/** A new secret for the app of the signed-in person, to add or change password + code (ticket #4): { secret, uri, qrSvg }. */
export const loadAccountTotp   = () => get('/api/admin/account/totp').then(response => response.data);
/** Password + code set up or changed; returns the new recovery codes (shown once). Needs a confirmation first. */
export const setUpMyPassword   = (data) => post('/api/admin/account/password-login', data).then(response => response.data.recoveryCodes);
/** Password + code removed (only while a passkey is left). Needs a confirmation first. */
export const removeMyPassword  = () => remove('/api/admin/account/password-login');

/* Signing in over the login of the provider (OIDC, #33): the browser goes there itself — these are addresses, no requests. */

/** Sign in at the provider. */
export const OIDC_SIGN_IN = '/api/auth/oidc/login';
/** The person of the invitation connects with the login. */
export const oidcConnectAddress = (token) => `/api/auth/oidc/connect?token=${encodeURIComponent(token)}`;
/** { available, name, connected } — the login of the provider and the signed-in person. */
export const loadMyOidc        = () => get('/api/admin/account/oidc').then(response => response.data);
/** Connecting starts (needs a confirmation first); the answer says where the browser goes: to the provider. */
export const startOidcConnect  = () => post('/api/admin/account/oidc').then(response => response.data.go);
/** Confirming by signing in at the provider again; the answer says where the browser goes. */
export const startOidcConfirm  = () => post('/api/admin/account/oidc/confirm').then(response => response.data.go);
/** Separated from the login (only while another way in is left). Needs a confirmation first. */
export const disconnectMyOidc  = () => remove('/api/admin/account/oidc');
