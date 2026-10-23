import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';

/** Readable message for what can go wrong with passkeys (cancelled, not supported, refused). */
export function passkeyError(err) {
    if (err?.name === 'NotAllowedError' || err?.name === 'AbortError') {
        return get('auth.cancelled');
    }
    if (typeof window.PublicKeyCredential === 'undefined') {
        return get('auth.notSupported');
    }
    const code = errorCode(err);
    if (code) {
        const text = get(`errors.${code}`);
        return text.startsWith('[') ? get('auth.failed') : text;
    }
    return get('auth.failed');
}
