import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';

/** The server does not answer (or not properly) before anything is known about the person: neither "sign in" nor "invitation invalid" would be true. */
export function unreachableText() {
    return html`
        <h1 class="pf-page__title">${get('auth.unreachableTitle')}</h1>
        <p class="pf-page__subtitle">${get('auth.unreachableText')}</p>
        <button type="button" class="pf-btn pf-btn--filled" @click="${() => location.reload()}">${icon('refresh')} ${get('common.reload')}</button>`;
}
