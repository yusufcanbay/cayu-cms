import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { baseLanguage, isEasy, pageViews, siteViews } from '../../../shared/utils/views.js';

/*
 * Page settings of the current view (title, address — a post's date and short text are set below its title) and which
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
    const missingViews = siteViews(site).filter(languageView => !page.translations[languageView]
        && (!isEasy(languageView) || page.translations[baseLanguage(languageView)]));
    const removable = (languageView) => pageViews(page, site).length > 1
        && !(!isEasy(languageView) && page.translations[`${languageView}-x-easy`]);
    return html`
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.pageFor', { view: viewLabel(view) })}</h3>
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-page-title">${get('editor.pageTitle')}</label>
                <input class="pf-input" id="cayu-page-title" required maxlength="255" .value="${translation.title}"
                    @change="${(event) => set('title', event.target.value.trim() || translation.title)}">
            </div>
            ${isEasy(view) ? '' : html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-page-slug">${get('pages.new.address')}</label>
                    <span class="pf-hint" id="cayu-page-slug-hint">${get('editor.slugHint')}</span>
                    <input class="pf-input" id="cayu-page-slug" maxlength="200" .value="${translation.slug ?? ''}"
                        aria-describedby="cayu-page-slug-hint"
                        @change="${(event) => set('slug', event.target.value.trim())}">
                </div>`}
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.languages')}</h3>
            <ul class="cayu-panel__views" role="list">
                ${pageViews(page, site).map(languageView => html`
                    <li class="cayu-panel__view">
                        <span>${viewLabel(languageView)}</span>
                        ${removable(languageView) ? html`
                            <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                                aria-label="${get('editor.removeViewLabel', { view: viewLabel(languageView) })}"
                                @click="${() => ctx.onRemoveView(languageView)}">${get('editor.removeView')}</button>` : ''}
                    </li>`)}
            </ul>
            ${missingViews.map(languageView => html`
                <button type="button" class="pf-btn pf-btn--outlined" @click="${() => ctx.onAddView(languageView)}">
                    ${get('editor.addView', { view: viewLabel(languageView) })}
                </button>`)}
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.template')}</h3>
            <p class="pf-hint" id="cayu-page-template-hint">${get('editor.templateHint')}</p>
            <button type="button" class="pf-btn pf-btn--outlined" aria-describedby="cayu-page-template-hint"
                @click="${() => ctx.onSaveTemplate()}">${get('editor.saveAsTemplate')}</button>
        </div>
    `;
}
