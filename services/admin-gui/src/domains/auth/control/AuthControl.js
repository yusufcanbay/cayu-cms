import { get, post } from '../../../shared/services/Action.js';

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
    await new WebAuthn().login({});
}
