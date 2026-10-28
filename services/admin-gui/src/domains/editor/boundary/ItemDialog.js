import { html, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';

/**
 * A small dialog with the fields of one list entry clicked in the page (e.g. a row of the opening hours). Changes
 * apply at once (renderFields draws them anew via the returned rerender); "Done" or Escape closes it, "Remove" removes
 * the entry. Resolves 'done' or 'removed'.
 */
export function itemDialog({ title, renderFields }) {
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
                close('done');
            }
        };
        document.addEventListener('keydown', onKey);
        const draw = () => render(html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-item-title"
                    @submit="${(e) => { e.preventDefault(); close('done'); }}">
                    <h2 class="pf-dialog__title" id="cayu-item-title">${title}</h2>
                    ${renderFields(draw)}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => close('removed')}">
                            ${get('editor.item.remove')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled">${get('editor.item.done')}</button>
                    </div>
                </form>
            </div>`, host);
        draw();
        focusInAdmin(host.querySelector('input, select'));
    });
}
