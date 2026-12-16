/** Where the admin was when it went to the provider to confirm — so it comes back there (sessionStorage: this tab only). */
export const RETURN_KEY = 'cayu-oidc-return';
/** Without a saved place (another tab, storage off): the start of the admin. */
const START = '/admin/pages';

/**
 * Back from confirming at the provider (/admin/?confirmed=oidc|failed): where to go on and what to say (text key) — or null when the address says
 * nothing of it. Only places in the admin count: a saved place elsewhere would lead out of it.
 */
export function returnAfterConfirm(search, saved) {
    const result = new URLSearchParams(search).get('confirmed');
    if (result !== 'oidc' && result !== 'failed') {
        return null;
    }
    let path = START;
    if (saved?.startsWith('/admin/') && !saved.startsWith('/admin//')) {
        path = saved;
    }
    let message = 'auth.oidcConfirmFailed';
    if (result === 'oidc') {
        message = 'auth.oidcConfirmed';
    }
    return { path, message };
}
