import { html, nothing } from '../../libs/lit-html.js';
import { get } from '../../App.js';

/*
 * Parts every page of the admin has the same way: the spinner while it loads, its errors and its heading.
 */

/** Spinner while a page or part of it loads. */
export function spinner() {
    return html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`;
}

/** An error as an alert — nothing without one; several errors (a list) one below the other. */
export function errorBanner(error) {
    const errors = Array.isArray(error) ? error : [error];
    if (!errors.some(Boolean)) {
        return nothing;
    }
    const content = Array.isArray(error) ? error.map(text => html`<div>${text}</div>`) : error;
    return html`<div class="pf-banner pf-banner--error" role="alert">${content}</div>`;
}

/** Heading of a page: title, a sentence what it is for and — if given — its buttons on the right. */
export function pageHeader(title, subtitle, actions = nothing) {
    return html`
        <div class="pf-page__header">
            <div class="pf-page__heading">
                <h1 class="pf-page__title">${title}</h1>
                <p class="pf-page__subtitle">${subtitle}</p>
            </div>
            ${actions === nothing ? nothing : html`<div class="pf-page__actions">${actions}</div>`}
        </div>`;
}
