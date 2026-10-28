import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { focusInAdmin } from '../utils/focus.js';

/**
 * Modal with one text input. Resolves the trimmed value, or null when cancelled.
 */
export function promptDialog({ title, label, hint = '', value = '', confirmLabel }) {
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
        const submit = (e) => {
            e.preventDefault();
            const input = host.querySelector('input').value.trim();
            close(input === '' ? null : input);
        };
        render(html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-prompt-title" @submit="${submit}">
                    <h2 class="pf-dialog__title" id="cayu-prompt-title">${title}</h2>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-prompt-input">${label}</label>
                        ${hint ? html`<span class="pf-field__hint" id="cayu-prompt-hint">${hint}</span>` : ''}
                        <input class="pf-input" id="cayu-prompt-input" autocomplete="off" .value="${value}"
                            aria-describedby="${hint ? 'cayu-prompt-hint' : ''}">
                    </div>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled">${confirmLabel}</button>
                    </div>
                </form>
            </div>
        `, host);
        focusInAdmin(host.querySelector('input'));
    });
}

/** Address of a link in formatted text — empty for a new one, the current one to change it. */
export function linkDialog(current = '') {
    return promptDialog({
        title: get(current ? 'richText.changeLink' : 'richText.link'), label: get('fields.link'), hint: get('fieldHints.url'),
        value: current, confirmLabel: get(current ? 'richText.changeLinkConfirm' : 'richText.linkConfirm'),
    });
}

