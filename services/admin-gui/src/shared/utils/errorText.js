import { get } from '../../App.js';
import { errorCode, isCancelled } from '../services/Action.js';

/**
 * What went wrong, in words for the person: the text for the error code of the admin API, else the fallback — also
 * when there is no text for the code yet. The details of the error fill its values, e.g. {{status}} (the answer of a
 * webhook) or {{max}} (a limit). Null when the person cancelled the passkey confirmation: then nothing went wrong.
 */
export function errorText(err, fallbackKey = 'errors.generic') {
    // cancelled at the passkey: nothing to report (null — the page shows no error)
    if (isCancelled(err)) {
        return null;
    }
    const code = errorCode(err);
    const details = err?.response?.data?.details ?? {};
    const text = code ? get(`errors.${code}`, details) : '';
    return text && !text.startsWith('[') ? text : get(fallbackKey);
}
