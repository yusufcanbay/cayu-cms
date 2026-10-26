import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';

/**
 * Modal choice between a few actions (buttons, the last one is the main action). Resolves the chosen id, null on
 * cancel. Escape and the scrim cancel; focus goes to the main action and back to the opener afterwards.
 */
export function choiceDialog({ title, text, choices }) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            render(html``, host);
            host.remove();
            opener?.focus?.();
            resolve(result);
        };
        const onKey = (e) => {
            if (e.key === 'Escape') {
                close(null);
            }
        };
        document.addEventListener('keydown', onKey);
        render(html`
            <div class="pf-dialog-scrim" @click="${(e) => { if (e.target === e.currentTarget) { close(null); } }}">
                <div class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-choice-title" aria-describedby="cayu-choice-text">
                    <h2 class="pf-dialog__title" id="cayu-choice-title">${title}</h2>
                    <p class="pf-dialog__text" id="cayu-choice-text">${text}</p>
                    <div class="pf-dialog__actions">
                        <button class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                        ${choices.map((choice, index) => html`
                            <button class="pf-btn ${index === choices.length - 1 ? 'pf-btn--filled' : 'pf-btn--outlined'}"
                                ?data-main="${index === choices.length - 1}" @click="${() => close(choice.id)}">${choice.label}</button>`)}
                    </div>
                </div>
            </div>
        `, host);
        host.querySelector('[data-main]').focus();
    });
}

/**
 * Modal yes/no question. Resolves true on confirm. Escape and the scrim cancel; focus goes to the cancel
 * button (the safe choice) and back to the opener afterwards.
 */
export function confirmDialog({ title, text, confirmLabel, danger = false }) {
    return new Promise((resolve) => {
        const opener = document.activeElement;
        const host = document.createElement('div');
        document.body.appendChild(host);
        const close = (result) => {
            document.removeEventListener('keydown', onKey);
            render(html``, host);
            host.remove();
            opener?.focus?.();
            resolve(result);
        };
        const onKey = (e) => {
            if (e.key === 'Escape') {
                close(false);
            }
        };
        document.addEventListener('keydown', onKey);
        render(html`
            <div class="pf-dialog-scrim" @click="${(e) => { if (e.target === e.currentTarget) { close(false); } }}">
                <div class="pf-dialog" role="alertdialog" aria-modal="true"
                    aria-labelledby="cayu-confirm-title" aria-describedby="cayu-confirm-text">
                    <h2 class="pf-dialog__title" id="cayu-confirm-title">${title}</h2>
                    <p class="pf-dialog__text" id="cayu-confirm-text">${text}</p>
                    <div class="pf-dialog__actions">
                        <button class="pf-btn pf-btn--text" data-cancel @click="${() => close(false)}">${get('common.cancel')}</button>
                        <button class="pf-btn ${danger ? 'pf-btn--danger' : 'pf-btn--filled'}" @click="${() => close(true)}">${confirmLabel}</button>
                    </div>
                </div>
            </div>
        `, host);
        host.querySelector('[data-cancel]').focus();
    });
}
