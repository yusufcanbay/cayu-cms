import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { ignoreWordBeforePublishing } from '../control/PageCheckRequests.js';
import { publishCheckOpened } from '../entity/PageCheckSlice.js';
import { describeHint, hintList, viewName } from './HintList.js';

/**
 * Before a page goes online: its accessibility hints, view by view. Resolves 'publish' (publish anyway), { view, hint }
 * (show that place in the page), 'ai' (check with the AI first, if it is switched on) or null (back to the page). Only
 * hints — publishing stays possible. The hints are in the store (pageCheck).
 *
 * @param groups [{ view, hints }] — only views with hints (none: only the offer of the AI check)
 * @param ai     the AI check's status — switched on, it is offered before publishing
 */
export function publishCheckDialog(groups, ai = { enabled: false }) {
    const several = groups.length > 1;
    store.dispatch(publishCheckOpened(groups));
    return openDialog(({ close, draw }) => {
        // "not on this website": the word's hints go from every view of its language at once
        const ignore = (hint, view) => store.dispatch(ignoreWordBeforePublishing({ hint, view }));
        const view = () => {
            const { hints: groups, error } = store.getState().pageCheck;
            const count = groups.reduce((sum, group) => sum + group.hints.length, 0);
            return html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-hints-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-hints-title"
                    aria-describedby="cayu-hints-intro">
                    <h2 class="pf-dialog__title" id="cayu-hints-title">${get('accessibility.dialogTitle')}</h2>
                    <p class="pf-dialog__text" id="cayu-hints-intro">${count
                        ? introText(count) : get('accessibility.ai.beforePublishing')}</p>
                    ${errorBanner(infoText(error))}
                    ${groups.map(group => html`
                        ${several ? html`<h3 class="cayu-hints__view">${viewName(group.view)}</h3>` : ''}
                        ${hintList(group.hints, hint => html`
                            <button type="button" class="pf-btn pf-btn--text cayu-hints__show"
                                aria-label="${get('accessibility.show')}: ${describeHint(hint).title}"
                                @click="${() => close({ view: group.view, hint })}">${get('accessibility.showShort')}</button>`,
                            hint => ignore(hint, group.view))}`)}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('accessibility.back')}</button>
                        ${ai.enabled ? html`
                            <button type="button" class="pf-btn pf-btn--tonal" @click="${() => close('ai')}">${get('accessibility.ai.checkFirst')}</button>` : ''}
                        <button type="button" class="pf-btn pf-btn--filled" @click="${() => close('publish')}">
                            ${get(count ? 'accessibility.publishAnyway' : 'accessibility.ai.publish')}</button>
                    </div>
                </div>
            </div>`;
        };
        // the safe way first: Enter by mistake does not publish
        return { view, focus: '.cayu-hints-dialog .pf-dialog__actions .pf-btn--text', closed: store.subscribe(draw) };
    });
}

/** One hint in the singular ("1 Hinweis … ihn beheben"), more in the plural. */
function introText(count) {
    if (count === 1) {
        return get('accessibility.dialogIntroOne');
    }
    return get('accessibility.dialogIntro', { count });
}
