import { html } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { openDialog } from './Dialog.js';

/**
 * Modal with one text input. Resolves the trimmed value, or null when cancelled.
 */
export function promptDialog({ title, label, hint = '', value = '', confirmLabel }) {
    return openDialog(({ host, close }) => {
        const submit = (event) => {
            event.preventDefault();
            const input = host.querySelector('input').value.trim();
            close(input === '' ? null : input);
        };
        return {
            view: () => html`
                <div class="pf-dialog-scrim">
                    <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-prompt-title" @submit="${submit}">
                        <h2 class="pf-dialog__title" id="cayu-prompt-title">${title}</h2>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-prompt-input">${label}</label>
                            ${hint ? html`<span class="pf-hint" id="cayu-prompt-hint">${hint}</span>` : ''}
                            <input class="pf-input" id="cayu-prompt-input" autocomplete="off" .value="${value}"
                                aria-describedby="${hint ? 'cayu-prompt-hint' : ''}">
                        </div>
                        <div class="pf-dialog__actions">
                            <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                            <button type="submit" class="pf-btn pf-btn--filled">${confirmLabel}</button>
                        </div>
                    </form>
                </div>`,
            focus: 'input',
        };
    });
}

/** Address of a link in formatted text — empty for a new one, the current one to change it. */
export function linkDialog(current = '') {
    return promptDialog({
        title: get(current ? 'richText.changeLink' : 'richText.link'), label: get('fields.link'), hint: get('fieldHints.url'),
        value: current, confirmLabel: get(current ? 'richText.changeLinkConfirm' : 'richText.linkConfirm'),
    });
}

