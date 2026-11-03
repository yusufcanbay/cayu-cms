import { get } from '../../../App.js';
import { errorText } from '../../../shared/utils/errorText.js';

/** Readable message for what can go wrong with passkeys (cancelled, already on this device, not supported, refused). */
export function passkeyError(err) {
    if (err?.name === 'NotAllowedError' || err?.name === 'AbortError') {
        return get('auth.cancelled');
    }
    // the device already holds a passkey of this person (setting up a second one on the same device)
    if (err?.name === 'InvalidStateError') {
        return get('auth.alreadyRegistered');
    }
    if (typeof window.PublicKeyCredential === 'undefined') {
        return get('auth.notSupported');
    }
    return errorText(err, 'auth.failed');
}
