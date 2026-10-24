import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { baseLanguage, isEasy, siteViews } from '../../../shared/utils/views.js';

/*
 * Page settings of the current view (title, description for search engines, address; posts: their date) and which
 * language views the page has.
 *
 * ctx: { page, site, view, viewLabel(view), onChange(), onAddView(view), onRemoveView(view), onSaveTemplate() }
 */
export function pagePanel(ctx) {
    const { page, site, view, viewLabel } = ctx;
    const translation = page.translations[view];
    const set = (key, value) => {
        translation[key] = value === '' && key !== 'title' ? null : value;
        ctx.onChange();
    };
    const missingViews = siteViews(site).filter(v => !page.translations[v]
        && (!isEasy(v) || page.translations[baseLanguage(v)]));
    const removable = (v) => Object.keys(page.translations).length > 1
        && !(!isEasy(v) && page.translations[`${v}-x-easy`]);
    return html`
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.pageFor', { view: viewLabel(view) })}</h3>
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-page-title">${get('editor.pageTitle')}</label>
                <input class="pf-input" id="cayu-page-title" required maxlength="255" .value="${translation.title}"
                    @change="${(e) => set('title', e.target.value.trim() || translation.title)}">
            </div>
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-page-description">${get('editor.description')}</label>
                <span class="pf-field__hint" id="cayu-page-description-hint">${get('editor.descriptionHint')}</span>
                <textarea class="pf-input pf-input--textarea" id="cayu-page-description" maxlength="500" rows="3"
                    aria-describedby="cayu-page-description-hint"
                    .value="${translation.description ?? ''}"
                    @change="${(e) => set('description', e.target.value.trim())}"></textarea>
            </div>
            ${isEasy(view) ? '' : html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-page-slug">${get('pages.new.address')}</label>
                    <span class="pf-field__hint" id="cayu-page-slug-hint">${get('editor.slugHint')}</span>
                    <input class="pf-input" id="cayu-page-slug" maxlength="200" .value="${translation.slug ?? ''}"
                        aria-describedby="cayu-page-slug-hint"
                        @change="${(e) => set('slug', e.target.value.trim())}">
                </div>`}
            ${page.type === 'POST' ? html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-page-post-date">${get('editor.postDate')}</label>
                    <span class="pf-field__hint" id="cayu-page-post-date-hint">${get('editor.postDateHint')}</span>
                    <input class="pf-input" id="cayu-page-post-date" type="date" .value="${page.postDate ?? ''}"
                        aria-describedby="cayu-page-post-date-hint"
                        @change="${(e) => { if (e.target.value) { page.postDate = e.target.value; ctx.onChange(); } }}">
                </div>` : ''}
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.languages')}</h3>
            <ul class="cayu-panel__views" role="list">
                ${Object.keys(page.translations).sort().map(v => html`
                    <li class="cayu-panel__view">
                        <span>${viewLabel(v)}</span>
                        ${removable(v) ? html`
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                aria-label="${get('editor.removeViewLabel', { view: viewLabel(v) })}"
                                @click="${() => ctx.onRemoveView(v)}">${get('editor.removeView')}</button>` : ''}
                    </li>`)}
            </ul>
            ${missingViews.map(v => html`
                <button type="button" class="pf-btn pf-btn--outlined" @click="${() => ctx.onAddView(v)}">
                    ${get('editor.addView', { view: viewLabel(v) })}
                </button>`)}
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.template')}</h3>
            <p class="pf-field__hint" id="cayu-page-template-hint">${get('editor.templateHint')}</p>
            <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="cayu-page-template-hint"
                @click="${() => ctx.onSaveTemplate()}">${get('editor.saveAsTemplate')}</button>
        </div>
    `;
}
