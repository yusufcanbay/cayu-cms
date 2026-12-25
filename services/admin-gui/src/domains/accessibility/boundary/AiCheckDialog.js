import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { runAiCheck } from '../control/PageCheckRequests.js';
import { aiCheckOpened } from '../entity/PageCheckSlice.js';
import { viewName } from './HintList.js';
import { quoted } from '../../../shared/utils/quoted.js';

/**
 * The AI check of a page: first what is sent and to whom (nothing goes before "Check now"), then the AI's view, marked
 * as such; its state is in the store (pageCheck.ai). Resolves { view, blockId } (show that place), 'publish' (when asked before publishing) or null.
 *
 * @param pageId    the page
 * @param views     the views to check (before publishing: every view that goes online)
 * @param status    { provider, model, images } of the AI check
 * @param publishing asked before publishing: the way on is "Publish"
 */
export function aiCheckDialog({ pageId, views, status, publishing = false }) {
    store.dispatch(aiCheckOpened());
    return openDialog(({ host, close, draw }) => {
        const run = async () => {
            await store.dispatch(runAiCheck({ pageId, views }));
            // closed while the AI was still looking: nothing to show, and the focus stays where the person is now
            if (!host.isConnected) {
                return;
            }
            draw();
            host.querySelector('.cayu-ai-dialog .pf-dialog__title')?.focus();
        };
        const provider = get(`accessibility.ai.providers.${status.provider}`);
        const view = () => {
            const { step, groups, error } = store.getState().pageCheck.ai;
            const found = groups.reduce((sum, group) => sum + group.hints.length, 0);
            return html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-hints-dialog cayu-ai-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-ai-title"
                    aria-describedby="cayu-ai-intro" aria-busy="${step === 'running'}">
                    <h2 class="pf-dialog__title" id="cayu-ai-title" tabindex="-1">${get('accessibility.ai.dialogTitle')}</h2>
                    ${step === 'done' ? html`
                        <p class="pf-dialog__text" id="cayu-ai-intro" role="status">${found
                            ? get('accessibility.ai.resultIntro', { provider }) : get('accessibility.ai.nothing', { provider })}</p>
                        ${groups.filter(group => group.hints.length).map(group => html`
                            ${views.length > 1 ? html`<h3 class="cayu-hints__view">${viewName(group.view)}</h3>` : ''}
                            <ul class="cayu-hints">
                                ${group.hints.map(hint => html`
                                    <li class="cayu-hints__item">
                                        <div class="cayu-hints__text">
                                            <p class="cayu-hints__title"><span class="cayu-hints__ai-tag">${get('accessibility.ai.tag')}</span>
                                                ${hint.text ? quoted(hint.text, get) : get('accessibility.ai.wholePage')}</p>
                                            <p class="cayu-hints__why">${hint.problem}</p>
                                            ${hint.suggestion ? html`<p class="cayu-hints__why">${get('accessibility.ai.better')} ${hint.suggestion}</p>` : ''}
                                        </div>
                                        ${hint.blockId ? html`
                                            <button type="button" class="pf-btn pf-btn--text cayu-hints__show"
                                                @click="${() => close({ view: group.view, blockId: hint.blockId })}">${get('accessibility.showShort')}</button>` : ''}
                                    </li>`)}
                            </ul>`)}
                        <p class="pf-hint">${get('accessibility.ai.advice')}</p>` : html`
                        <p class="pf-dialog__text" id="cayu-ai-intro">${get(status.images ? 'accessibility.ai.sendWithPhotos' : 'accessibility.ai.send',
                            { provider, model: status.model ?? '' })}</p>
                        ${infoText(error) ? html`<p class="pf-banner pf-banner--error" role="alert">${infoText(error)}</p>` : ''}
                        ${step === 'running' ? html`<p class="pf-hint" role="status">${get('accessibility.ai.running')}</p>` : ''}`}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">
                            ${get(publishing ? 'accessibility.back' : 'accessibility.ai.close')}</button>
                        ${step === 'done' ? (publishing ? html`
                            <button type="button" class="pf-btn pf-btn--filled" @click="${() => close('publish')}">
                                ${get(found ? 'accessibility.publishAnyway' : 'accessibility.ai.publish')}</button>` : '') : html`
                            <button type="button" class="pf-btn pf-btn--filled" ?disabled="${step === 'running'}" @click="${run}">
                                ${get('accessibility.ai.checkNow')}</button>`}
                    </div>
                </div>
            </div>`;
        };
        // the safe way first: nothing is sent by an Enter by mistake
        return { view, focus: '.cayu-ai-dialog .pf-dialog__actions .pf-btn--text', closed: store.subscribe(draw) };
    });
}
