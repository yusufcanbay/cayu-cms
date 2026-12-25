import { html } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { openDialog } from './Dialog.js';

/** Modal message that waits until it was read: one button to close it, Escape closes it as well. */
export function messageDialog({ title, text }) {
    return openDialog(({ close }) => ({
        view: () => html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog" role="alertdialog" aria-modal="true"
                    aria-labelledby="cayu-message-title" aria-describedby="cayu-message-text">
                    <h2 class="pf-dialog__title" id="cayu-message-title">${title}</h2>
                    <p class="pf-dialog__text" id="cayu-message-text">${text}</p>
                    <div class="pf-dialog__actions">
                        <button class="pf-btn pf-btn--filled" data-close @click="${() => close()}">${get('common.close')}</button>
                    </div>
                </div>
            </div>`,
        focus: '[data-close]',
    }));
}

/**
 * Modal yes/no question. Resolves true on confirm. Escape and the scrim cancel; focus goes to the cancel
 * button (the safe choice) and back to the opener afterwards.
 */
export function confirmDialog({ title, text, confirmLabel, danger = false }) {
    return openDialog(({ close }) => ({
        view: () => html`
            <div class="pf-dialog-scrim" @click="${(event) => { if (event.target === event.currentTarget) { close(false); } }}">
                <div class="pf-dialog" role="alertdialog" aria-modal="true"
                    aria-labelledby="cayu-confirm-title" aria-describedby="cayu-confirm-text">
                    <h2 class="pf-dialog__title" id="cayu-confirm-title">${title}</h2>
                    <p class="pf-dialog__text" id="cayu-confirm-text">${text}</p>
                    <div class="pf-dialog__actions">
                        <button class="pf-btn pf-btn--text" data-cancel @click="${() => close(false)}">${get('common.cancel')}</button>
                        <button class="pf-btn ${danger ? 'pf-btn--danger' : 'pf-btn--filled'}" @click="${() => close(true)}">${confirmLabel}</button>
                    </div>
                </div>
            </div>`,
        focus: '[data-cancel]',
    }), { escapeResult: false });
}
