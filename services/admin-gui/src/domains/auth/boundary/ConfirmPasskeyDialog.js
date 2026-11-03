import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { confirmWithPasskey, loadConfirmed } from '../control/AuthControl.js';
import { passkeyError } from './PasskeyErrors.js';

/**
 * "Confirm with your passkey" before a protected action. The passkey is only asked for after a click in the dialog —
 * browsers (Safari) want a click right before. Resolves true when confirmed, false when cancelled.
 */
export function confirmPasskey() {
    return openDialog(({ close, draw }) => {
        let busy = false;
        let error = null;
        const confirm = async () => {
            busy = true;
            error = null;
            draw();
            try {
                await confirmWithPasskey();
                close(true);
            } catch (err) {
                busy = false;
                error = passkeyError(err);
                draw();
            }
        };
        return {
            view: () => html`
                <div class="pf-dialog-scrim" @click="${(event) => { if (event.target === event.currentTarget) { close(false); } }}">
                    <div class="pf-dialog" role="dialog" aria-modal="true"
                        aria-labelledby="cayu-confirm-passkey-title" aria-describedby="cayu-confirm-passkey-text">
                        <h2 class="pf-dialog__title" id="cayu-confirm-passkey-title">${get('auth.confirmTitle')}</h2>
                        <p class="pf-dialog__text" id="cayu-confirm-passkey-text">${get('auth.confirmText')}</p>
                        ${errorBanner(error)}
                        <div class="pf-dialog__actions">
                            <button class="pf-btn pf-btn--text" @click="${() => close(false)}">${get('common.cancel')}</button>
                            <button class="pf-btn pf-btn--filled" data-confirm ?disabled="${busy}" @click="${confirm}">
                                ${icon('key')} ${get('auth.confirmButton')}
                            </button>
                        </div>
                    </div>
                </div>`,
            focus: '[data-confirm]',
        };
    }, { escapeResult: false });
}

/** For actions that are no request of the admin (a download): ask first if needed. */
export async function ensureConfirmed() {
    const confirmed = await loadConfirmed();
    return confirmed || confirmPasskey();
}
