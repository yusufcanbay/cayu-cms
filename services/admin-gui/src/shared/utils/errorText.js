import { get } from '../../App.js';
import { errorInfo } from '../services/Action.js';

/**
 * What went wrong, in words for the person: the text for the error code of the admin API, else the fallback — also
 * when there is no text for the code yet. The details of the error fill its values, e.g. {{status}} (the answer of a
 * webhook) or {{max}} (a limit). Null when the person cancelled the passkey confirmation: then nothing went wrong.
 */
export function errorText(err, fallbackKey = 'errors.generic') {
    return infoText(errorInfo(err, fallbackKey));
}

/** The words for an error kept in the store (errorInfo), null when there is none or the person cancelled. */
export function infoText(info) {
    // cancelled at the passkey: nothing to report (null — the page shows no error)
    if (!info || info.cancelled) {
        return null;
    }
    const text = info.code ? get(`errors.${info.code}`, info.details) : '';
    return text && !text.startsWith('[') ? text : get(info.fallbackKey, info.details);
}
