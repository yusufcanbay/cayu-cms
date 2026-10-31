import { get } from '../../App.js';
import { errorCode } from '../services/Action.js';

/**
 * What went wrong, in words for the person: the text for the error code of the admin API, else the fallback — also
 * when there is no text for the code yet. details.status (the answer of a webhook) fills {status}.
 */
export function errorText(err, fallbackKey = 'errors.generic') {
    const code = errorCode(err);
    const status = err?.response?.data?.details?.status;
    const text = code ? get(`errors.${code}`, { status }) : '';
    return text && !text.startsWith('[') ? text : get(fallbackKey);
}
