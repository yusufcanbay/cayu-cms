import { html, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';

/**
 * Choice of a component to insert. Resolves the component type, or null when cancelled.
 */
export function addBlockDialog(schemas) {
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
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-add-block" role="dialog" aria-modal="true" aria-labelledby="cayu-add-title">
                    <h2 class="pf-dialog__title" id="cayu-add-title">${get('editor.addComponent')}</h2>
                    <ul class="cayu-add-block__list" role="list">
                        ${schemas.map(schema => html`
                            <li>
                                <button type="button" class="cayu-add-block__choice" @click="${() => close(schema.type)}">
                                    <span class="cayu-add-block__name">${get(`components.${schema.type}`)}</span>
                                    <span class="cayu-add-block__hint">${get(`componentHints.${schema.type}`)}</span>
                                </button>
                            </li>
                        `)}
                    </ul>
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `, host);
        host.querySelector('.cayu-add-block__choice')?.focus();
    });
}
