import { html } from '../../../libs/lit-html.js';
import { baseLanguage, pageTitle } from '../../../shared/utils/views.js';
import { PAGE_TYPE } from '../../../shared/contracts.js';

/** The language a text field of the builder is in ("DE"), next to its label. */
export const viewTag = (view) => html`<span class="cayu-view-tag">${baseLanguage(view).toUpperCase()}</span>`;

/** Pages to choose (privacy page, link of a checkbox) as options of cayu-select: only pages, no posts — "—" first for none. */
export const pageOptions = (pages, language) => [{ value: '', label: '—' },
    ...pages.filter(page => page.type === PAGE_TYPE.PAGE).map(page => ({ value: page.id, label: pageTitle(page, language) }))];
