import { html } from '../../../libs/lit-html.js';
import { baseLanguage, pageTitle } from '../../../shared/utils/views.js';
import { PAGE_TYPE } from '../../../shared/contracts.js';

/** The language a text field of the builder is in ("DE"), next to its label. */
export const viewTag = (view) => html`<span class="cayu-view-tag">${baseLanguage(view).toUpperCase()}</span>`;

/** Pages to choose (privacy page, link of a checkbox): only pages, no posts — "—" first for none. */
export const pageOptions = (pages, chosenId, language) => html`
    <option value="" ?selected="${!chosenId}">—</option>
    ${pages.filter(page => page.type === PAGE_TYPE.PAGE).map(page => html`
        <option value="${page.id}" ?selected="${page.id === chosenId}">${pageTitle(page, language)}</option>`)}`;
