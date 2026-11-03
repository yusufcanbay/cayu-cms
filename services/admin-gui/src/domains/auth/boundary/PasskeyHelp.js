import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';

/** Fold-out help where passkeys are set up: other ways than a fingerprint (Windows PIN, phone, security key). */
export function passkeyHelp() {
    return html`
        <details class="cayu-help">
            <summary class="cayu-help__summary">${get('auth.help.title')}</summary>
            <ul class="cayu-help__list">
                <li>${get('auth.help.pin')}</li>
                <li>${get('auth.help.phone')}</li>
                <li>${get('auth.help.key')}</li>
                <li>${get('auth.help.shared')}</li>
            </ul>
        </details>`;
}
