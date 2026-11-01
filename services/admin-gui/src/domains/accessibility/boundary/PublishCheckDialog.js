import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { describeHint } from '../control/AccessibilityControl.js';
import { hintList, viewName } from './HintList.js';

/**
 * Before a page goes online: its accessibility hints, view by view. Resolves 'publish' (publish anyway), { view, hint }
 * (show that place in the page) or null (back to the page). Only hints — publishing stays possible.
 *
 * @param groups [{ view, hints }] — only views with hints
 */
export function publishCheckDialog(groups) {
    const count = groups.reduce((sum, group) => sum + group.hints.length, 0);
    const several = groups.length > 1;
    return openDialog(({ close }) => {
        const view = () => html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-hints-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-hints-title"
                    aria-describedby="cayu-hints-intro">
                    <h2 class="pf-dialog__title" id="cayu-hints-title">${get('accessibility.dialogTitle')}</h2>
                    <p class="pf-dialog__text" id="cayu-hints-intro">${get('accessibility.dialogIntro', { count })}</p>
                    ${groups.map(group => html`
                        ${several ? html`<h3 class="cayu-hints__view">${viewName(group.view)}</h3>` : ''}
                        ${hintList(group.hints, hint => html`
                            <button type="button" class="pf-btn pf-btn--text cayu-hints__show"
                                aria-label="${get('accessibility.show')}: ${describeHint(hint).title}"
                                @click="${() => close({ view: group.view, hint })}">${get('accessibility.showShort')}</button>`)}`)}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('accessibility.back')}</button>
                        <button type="button" class="pf-btn pf-btn--filled" @click="${() => close('publish')}">${get('accessibility.publishAnyway')}</button>
                    </div>
                </div>
            </div>`;
        // the safe way first: Enter by mistake does not publish
        return { view, focus: '.cayu-hints-dialog .pf-dialog__actions .pf-btn--text' };
    });
}
