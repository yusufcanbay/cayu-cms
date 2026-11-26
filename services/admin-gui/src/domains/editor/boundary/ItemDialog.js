import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { openDialog } from '../../../shared/components/Dialog.js';

/**
 * A small dialog with the fields of one list entry clicked in the page (e.g. a row of the opening hours). Changes
 * apply at once (renderFields draws them anew via the returned rerender); "Done" or Escape closes it, "Remove" removes
 * the entry, "Cancel" puts it back as it was. Resolves 'done', 'removed' or 'cancelled'.
 */
export function itemDialog({ title, renderFields }) {
    return openDialog(({ host, close, draw }) => {
        const view = () => html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-item-title"
                    @submit="${(event) => { event.preventDefault(); close('done'); }}">
                    <h2 class="pf-dialog__title" id="cayu-item-title">${title}</h2>
                    ${renderFields(draw)}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => close('removed')}">
                            ${get('editor.item.remove')}</button>
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close('cancelled')}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled">${get('editor.item.done')}</button>
                    </div>
                </form>
            </div>`;
        return { view, focus: 'input, select' };
    }, { escapeResult: 'done' });
}
