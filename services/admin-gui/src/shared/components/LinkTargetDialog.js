import { html } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { openDialog } from './Dialog.js';
import { focusInAdmin } from '../utils/focus.js';
import { pageTitle } from '../utils/views.js';
import { LINK_KINDS, formatLink, parseLink } from '../utils/linkTarget.js';

/**
 * Where a link leads — a page of the website (from a list, nobody types "/kontakt/"), a phone number, an e-mail address
 * or another website. Resolves the value to store, '' when the link is removed (only where it may be left out), or null
 * when cancelled.
 *
 * @param {object} options { current, pages, language, pathOf(page), removable }
 */
export function linkTargetDialog({ current, pages, language, pathOf, removable }) {
    return openDialog(({ host, close, draw }) => {
        const state = { ...parseLink(current, pages, pathOf), error: null };
        const choices = [...pages].sort((first, second) => pageTitle(first, language).localeCompare(pageTitle(second, language), language));
        if (state.kind === 'page' && !state.pageId && choices.length > 0) {
            state.pageId = choices[0].id;
        }
        const submit = (event) => {
            event.preventDefault();
            const result = formatLink(state);
            if (result.error) {
                state.error = result.error;
                draw();
                focusInAdmin(host.querySelector('#cayu-link-target'));
                return;
            }
            close(result.value);
        };
        const choose = (kind) => {
            if (kind !== state.kind) {
                state.kind = kind;
                state.text = '';
                state.error = null;
                draw();
            }
        };
        const view = () => html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog cayu-link-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-link-title"
                    @submit="${submit}" novalidate>
                    <h2 class="pf-dialog__title" id="cayu-link-title">${get('linkTarget.title')}</h2>
                    <fieldset class="cayu-link-dialog__kinds">
                        <legend class="pf-visually-hidden">${get('linkTarget.kind')}</legend>
                        <div class="pf-chip-set">
                            ${LINK_KINDS.map(kind => html`
                                <label class="pf-chip cayu-link-dialog__kind ${state.kind === kind ? 'pf-chip--selected' : ''}">
                                    <input class="pf-visually-hidden" type="radio" name="cayu-link-kind" .value="${kind}"
                                        .checked="${state.kind === kind}" @change="${() => choose(kind)}">
                                    ${get(`linkTarget.kinds.${kind}`)}
                                </label>`)}
                        </div>
                    </fieldset>
                    ${target()}
                    <div class="pf-dialog__actions">
                        ${removable && current ? html`<button type="button" class="pf-btn pf-btn--text pf-btn--danger cayu-link-dialog__remove"
                            @click="${() => close('')}">${get('linkTarget.remove')}</button>` : ''}
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled">${get('linkTarget.apply')}</button>
                    </div>
                </form>
            </div>`;
        // the field for the chosen kind: a list of the pages, or what to type with an example
        const target = () => {
            const error = state.error ? html`<span class="pf-field__error" id="cayu-link-error">${get(`linkTarget.errors.${state.error}`)}</span>` : '';
            const described = [state.kind === 'page' ? '' : 'cayu-link-hint', state.error ? 'cayu-link-error' : ''].filter(Boolean).join(' ');
            if (state.kind === 'page') {
                return html`
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-link-target">${get('linkTarget.page')}</label>
                        <select class="pf-input pf-input--select" id="cayu-link-target" aria-invalid="${state.error ? 'true' : 'false'}"
                            aria-describedby="${described}"
                            @change="${(event) => { state.pageId = event.target.value; state.error = null; }}">
                            ${state.pageId && !choices.some(page => page.id === state.pageId)
                                ? html`<option value="${state.pageId}" selected>${get('linkTarget.pageGone')}</option>` : ''}
                            ${choices.map(page => html`
                                <option value="${page.id}" ?selected="${page.id === state.pageId}">${pageTitle(page, language)}${pathOf(page) ? ` (${pathOf(page)})` : ''}</option>`)}
                        </select>
                        ${error}
                    </div>`;
            }
            const types = { phone: 'tel', email: 'email', web: 'url' };
            return html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-link-target">${get(`linkTarget.labels.${state.kind}`)}</label>
                    <span class="pf-hint" id="cayu-link-hint">${get(`linkTarget.hints.${state.kind}`)}</span>
                    <input class="pf-input" id="cayu-link-target" type="${types[state.kind]}" autocomplete="off" .value="${state.text}"
                        aria-invalid="${state.error ? 'true' : 'false'}" aria-describedby="${described}"
                        @input="${(event) => { state.text = event.target.value; }}">
                    ${error}
                </div>`;
        };
        return { view, focus: '#cayu-link-target' };
    });
}

/**
 * A link in formatted text, chosen like the link of a button: resolves the address, { href, text } for a page (its
 * title becomes the link's text when nothing was selected — nobody reads "page:…"), '' when removed, null when
 * cancelled. viewLanguage: the language of the text being edited.
 *
 * @param {object} options { current, pages, language, pathOf(page), viewLanguage }
 */
export async function richTextLinkDialog({ current, pages, language, pathOf, viewLanguage }) {
    const value = await linkTargetDialog({ current, pages, language, pathOf, removable: true });
    if (!value || !value.startsWith('page:')) {
        return value;
    }
    const page = pages.find(candidate => `page:${candidate.id}` === value);
    const text = page ? pageTitle(page, viewLanguage ?? language) : '';
    return { href: value, text };
}
