import { get } from '../../../App.js';
import { errorText } from '../../../shared/utils/errorText.js';

/** Readable message for what can go wrong with passkeys (cancelled, not supported, refused). */
export function passkeyError(err) {
    if (err?.name === 'NotAllowedError' || err?.name === 'AbortError') {
        return get('auth.cancelled');
    }
    if (typeof window.PublicKeyCredential === 'undefined') {
        return get('auth.notSupported');
    }
    return errorText(err, 'auth.failed');
}
