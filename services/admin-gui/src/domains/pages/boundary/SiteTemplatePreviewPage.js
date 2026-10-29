import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { Router } from '../../../libs/vaadin-router.js';
import { icon } from '../../../shared/icons.js';
import { loadSiteTemplates, loadTemplatePage, loadTemplatePages, siteTemplateName, siteTemplateText } from '../control/PageControl.js';

/**
 * A website template as a whole website, before it is chosen — to click through its pages (also to show it to a
 * customer), on a computer or as on a phone. Nothing is saved; on an empty website it can be taken from here.
 * Admins only.
 */
class SiteTemplatePreviewPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, template: null, pages: [], path: '/', width: 'wide', available: false, error: null };
    }

    onBeforeEnter(location) {
        this.templateKey = location.params.key;
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        try {
            const [{ available, templates }, pages] = await Promise.all([loadSiteTemplates(), loadTemplatePages(this.templateKey)]);
            const template = templates.find(found => found.key === this.templateKey);
            if (!template) {
                this._set({ loading: false, error: get('siteTemplates.preview.notFound') });
                return;
            }
            this._set({ loading: false, template, pages, available });
            await this._show(pages[0]?.path ?? '/');
        } catch {
            this._set({ loading: false, error: get('siteTemplates.preview.notFound') });
        }
    }

    async _show(path) {
        this._set({ path });
        const frame = this.querySelector('.cayu-template-preview__frame');
        if (frame) {
            frame.srcdoc = await loadTemplatePage(this.templateKey, path);
        }
    }

    /**
     * The frame shows the template, not the website: a link to one of its pages opens that page here, every other
     * link and every form stay where they are.
     */
    _wire(frame) {
        frame.addEventListener('load', () => {
            const doc = frame.contentDocument;
            doc?.addEventListener('click', (e) => {
                const link = e.target.closest?.('a[href]');
                const href = link?.getAttribute('href') ?? '';
                if (!link || href.startsWith('#')) {
                    return;
                }
                e.preventDefault();
                const path = href.split(/[?#]/)[0];
                if (this.state.pages.some(page => page.path === path)) {
                    this._show(path);
                }
            });
            doc?.addEventListener('submit', (e) => e.preventDefault());
        });
    }

    afterViewUpdate() {
        const frame = this.querySelector('.cayu-template-preview__frame');
        if (frame && !frame.dataset.wired) {
            frame.dataset.wired = 'true';
            this._wire(frame);
        }
    }

    view() {
        const { loading, template, pages, path, width, available, error } = this.state;
        const name = template ? siteTemplateName(template, get) : '';
        return html`
            <div class="pf-page cayu-template-preview">
                <a class="cayu-template-preview__back" href="/admin/site-templates">${icon('arrow-left', 18)} ${get('siteTemplates.preview.back')}</a>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${loading ? html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>` : ''}
                ${template ? html`
                    <div class="pf-page__header">
                        <div class="pf-page__heading">
                            <h1 class="pf-page__title">${name}</h1>
                            <p class="pf-page__subtitle">${siteTemplateText(template, get)}</p>
                        </div>
                        ${available ? html`
                            <div class="pf-page__actions">
                                <button type="button" class="pf-btn pf-btn--filled"
                                    @click="${() => Router.go({ pathname: '/admin/pages', search: `?template=${encodeURIComponent(template.key)}` })}">${get('siteTemplates.choose')}</button>
                            </div>` : ''}
                    </div>
                    <div class="cayu-template-preview__bar">
                        <div class="pf-field cayu-template-preview__page">
                            <label class="pf-field__label" for="cayu-tp-page">${get('siteTemplates.preview.page')}</label>
                            <select class="pf-input pf-input--select" id="cayu-tp-page" @change="${(e) => this._show(e.target.value)}">
                                ${pages.map(page => html`<option value="${page.path}" ?selected="${page.path === path}">${page.title}</option>`)}
                            </select>
                        </div>
                        <div class="pf-chip-set" role="radiogroup" aria-label="${get('siteTemplates.preview.width')}">
                            ${['wide', 'phone'].map(option => html`
                                <label class="pf-chip ${width === option ? 'pf-chip--selected' : ''}">
                                    <input class="pf-visually-hidden" type="radio" name="cayu-tp-width" .value="${option}"
                                        .checked="${width === option}" @change="${() => this._set({ width: option })}">
                                    ${icon(option === 'phone' ? 'device-mobile' : 'device-tv', 18)} ${get(`siteTemplates.preview.widths.${option}`)}
                                </label>`)}
                        </div>
                    </div>
                    <p class="cayu-template-preview__hint">${get('siteTemplates.preview.hint')}</p>` : ''}
                <div class="cayu-template-preview__stage ${width === 'phone' ? 'cayu-template-preview__stage--phone' : ''}" ?hidden="${!template}">
                    <iframe class="cayu-template-preview__frame" title="${get('siteTemplates.preview.frame', { name })}"></iframe>
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-site-template-preview-page', SiteTemplatePreviewPage);
