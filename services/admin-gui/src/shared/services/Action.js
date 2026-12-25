import axios from '../../libs/axios.min.js';

// Same origin: the admin is served by core (or through Caddy) next to /api/admin
const api = axios.create({ headers: { 'Content-Type': 'application/json' } });

// Asks for the passkey once more (set by AdminRoot); resolves true when confirmed
let confirmHandler = null;
let pendingConfirmation = null;

/** Who answers "this action needs the passkey once more" — the admin's confirmation dialog. */
export const setConfirmHandler = (handler) => { confirmHandler = handler; };

/** One dialog for requests refused at the same time; all of them are sent again after it. */
function askForConfirmation() {
    pendingConfirmation ??= Promise.resolve(confirmHandler()).finally(() => { pendingConfirmation = null; });
    return pendingConfirmation;
}

// 401 = not (or no longer) signed in → AdminRoot shows the login
// 403 auth.confirmRequired = a protected action → passkey once more, then the same request again
api.interceptors.response.use((res) => res, async (err) => {
    if (err.response?.status === 401 && !err.config?.url?.startsWith('/api/auth/')) {
        window.dispatchEvent(new Event('cayu-unauthorized'));
    }
    if (err.response?.status === 403 && errorCode(err) === 'auth.confirmRequired' && confirmHandler && !err.config.cayuConfirmed) {
        if (await askForConfirmation()) {
            return api.request({ ...err.config, cayuConfirmed: true });
        }
        // the person cancelled: nothing happened, and that is no mistake to report
        err.cayuCancelled = true;
    }
    return Promise.reject(err);
});

// options: e.g. { signal } so that a request no longer needed can be stopped
export const get    = (url, options) => api.get(url, options);
export const post   = (url, data)  => api.post(url, data);
export const put    = (url, data)  => api.put(url, data);
export const remove = (url)        => api.delete(url);
/** A file or several as FormData; the browser completes the type with the boundary between the parts. */
export const upload = (url, form)  => api.post(url, form, { headers: { 'Content-Type': 'multipart/form-data' } });

/** The request needed the passkey once more and the person cancelled — the action simply did not happen. */
export const isCancelled = (err) => err?.cayuCancelled === true;

/** From here on the server itself failed (HTTP 5xx). */
const SERVER_ERROR = 500;
/** HTTP: too many requests in a short time. */
const TOO_MANY_REQUESTS = 429;

/** No proper answer — no connection, an error in the server, too many requests: says nothing about what was asked for. */
export function isServerTrouble(err) {
    const status = err?.response?.status;
    return !status || status >= SERVER_ERROR || status === TOO_MANY_REQUESTS;
}

/** Stable error code of the admin API ({"code": "page.slugTaken"}), or null. */
export const errorCode = (err) => err?.response?.data?.code ?? null;

/**
 * What went wrong, as plain data for the store (an error object cannot go there): the code and its details, whether
 * the person cancelled, and the text key to show when there is no text for the code. errorText() makes the words.
 */
export const errorInfo = (err, fallbackKey = 'errors.generic') => ({
    code: errorCode(err),
    details: err?.response?.data?.details ?? {},
    cancelled: isCancelled(err),
    fallbackKey,
});
