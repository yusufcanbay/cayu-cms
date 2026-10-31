import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { siteTemplateName, siteTemplateText } from '../control/PageControl.js';

/**
 * A website template as a tile: photo, name, "own" when it is one, what it is for — and the buttons the place showing
 * it gives: actions(name) with the template's name for their labels.
 */
export function siteTemplateTile(template, actions) {
    const name = siteTemplateName(template, get);
    return html`
        <li class="cayu-site-templates__item">
            ${template.photo
                ? html`<img class="cayu-site-templates__photo" src="/api/admin/site-templates/${template.key}/photo" alt="" loading="lazy">`
                : html`<div class="cayu-site-templates__photo cayu-site-templates__photo--none" aria-hidden="true">${icon('template', 40)}</div>`}
            <h3 class="cayu-site-templates__name">${name}</h3>
            ${template.own ? html`<span class="cayu-site-templates__own">${get('siteTemplates.collection.own')}</span>` : ''}
            <p class="cayu-site-templates__text">${siteTemplateText(template, get)}</p>
            <div class="cayu-site-templates__actions">${actions(name)}</div>
        </li>`;
}
