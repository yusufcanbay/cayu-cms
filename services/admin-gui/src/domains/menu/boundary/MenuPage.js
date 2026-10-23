import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { baseLanguage, isEasy, pageTitle, siteViews } from '../../../shared/utils/views.js';
import { loadMenu, loadPages, loadSite, saveMenu } from '../../pages/control/PageControl.js';

const MENUS = ['MAIN', 'FOOTER'];

/**
 * Main menu and footer: entries point to a page or a link, labels per language, order with ↑ ↓.
 * Each menu is saved as a whole.
 */
class MenuPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, site: null, pages: [], menus: {}, dirty: {}, message: null, error: null };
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
        const [site, pages, main, footer] = await Promise.all([loadSite(), loadPages(), loadMenu('MAIN'), loadMenu('FOOTER')]);
        this._set({ loading: false, site, pages, menus: { MAIN: main, FOOTER: footer }, dirty: {} });
    }

    _change(menu, mutate) {
        mutate(this.state.menus[menu]);
        this.state.dirty[menu] = true;
        this._set({ message: null });
    }

    _viewLabel(view) {
        const language = baseLanguage(view).toUpperCase();
        return isEasy(view) ? `${language} ${get('views.easy')}` : language;
    }

    /** Choosing a page fills empty labels with the page's titles. */
    _choosePage(menu, item, pageId) {
        this._change(menu, () => {
            item.pageId = pageId || null;
            item.url = null;
            const page = this.state.pages.find(p => p.id === pageId);
            for (const [view, translation] of Object.entries(page?.translations ?? {})) {
                if (!isEasy(view) && !item.labels[view]) {
                    item.labels[view] = translation.title;
                }
            }
        });
    }

    async _save(menu) {
        this._set({ message: null, error: null });
        const items = this.state.menus[menu].map(item => ({
            labels: Object.fromEntries(Object.entries(item.labels).filter(([, label]) => label?.trim())),
            pageId: item.pageId || null,
            url: item.pageId ? null : (item.url?.trim() || null),
        }));
        try {
            await saveMenu(menu, items);
            this.state.dirty[menu] = false;
            this._set({ message: get('menu.saved', { menu: get(`menu.${menu}`) }) });
        } catch (err) {
            const code = errorCode(err);
            const text = code ? get(`errors.${code}`) : get('errors.invalidInput');
            this._set({ error: text.startsWith('[') ? get('errors.invalidInput') : text });
        }
    }

    _item(menu, item, index, count) {
        const views = siteViews(this.state.site);
        const defaultLanguage = this.state.site.defaultLanguage;
        const id = `cayu-menu-${menu}-${index}`;
        const target = item.pageId ? 'page' : item.url != null ? 'url' : 'page';
        return html`
            <li class="cayu-panel__item">
                <div class="cayu-panel__item-header">
                    <span class="cayu-panel__item-title">${get('editor.entry', { number: index + 1 })}</span>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === 0}"
                        aria-label="${get('editor.entryUp', { number: index + 1 })}"
                        @click="${() => this._change(menu, list => list.splice(index - 1, 0, list.splice(index, 1)[0]))}">↑</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === count - 1}"
                        aria-label="${get('editor.entryDown', { number: index + 1 })}"
                        @click="${() => this._change(menu, list => list.splice(index + 1, 0, list.splice(index, 1)[0]))}">↓</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                        aria-label="${get('editor.entryRemove', { number: index + 1 })}"
                        @click="${() => this._change(menu, list => list.splice(index, 1))}">✕</button>
                </div>
                <div class="cayu-menu__row">
                    <div class="pf-field">
                        <label class="pf-field__label" for="${id}-target">${get('menu.target')}</label>
                        <select class="pf-input pf-input--select" id="${id}-target"
                            @change="${(e) => this._change(menu, () => {
                                if (e.target.value === 'url') { item.pageId = null; item.url = item.url ?? ''; } else { item.url = null; }
                            })}">
                            <option value="page" ?selected="${target === 'page'}">${get('menu.page')}</option>
                            <option value="url" ?selected="${target === 'url'}">${get('menu.link')}</option>
                        </select>
                    </div>
                    ${target === 'page' ? html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-page">${get('menu.page')}</label>
                            <select class="pf-input pf-input--select" id="${id}-page" @change="${(e) => this._choosePage(menu, item, e.target.value)}">
                                <option value="" ?selected="${!item.pageId}">—</option>
                                ${this.state.pages.map(page => html`
                                    <option value="${page.id}" ?selected="${page.id === item.pageId}">${pageTitle(page, defaultLanguage)}</option>`)}
                            </select>
                        </div>` : html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-url">${get('menu.link')}</label>
                            <span class="pf-field__hint" id="${id}-url-hint">${get('fieldHints.url')}</span>
                            <input class="pf-input" id="${id}-url" inputmode="url" aria-describedby="${id}-url-hint" .value="${item.url ?? ''}"
                                @input="${(e) => this._change(menu, () => { item.url = e.target.value; })}">
                        </div>`}
                </div>
                <div class="cayu-menu__labels">
                    ${views.map(view => html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-label-${view}">${get('menu.label', { view: this._viewLabel(view) })}</label>
                            <input class="pf-input" id="${id}-label-${view}" maxlength="100"
                                placeholder="${isEasy(view) ? (item.labels[baseLanguage(view)] ?? '') : ''}"
                                .value="${item.labels[view] ?? ''}"
                                @input="${(e) => this._change(menu, () => { item.labels[view] = e.target.value; })}">
                        </div>`)}
                </div>
            </li>`;
    }

    _menu(menu) {
        const items = this.state.menus[menu];
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-menu-${menu}">
                <div class="pf-section__header">
                    <div class="pf-section__heading">
                        <h2 class="pf-section__title" id="cayu-menu-${menu}">${get(`menu.${menu}`)}</h2>
                        <p class="pf-section__subtitle">${get(`menu.${menu}Hint`)}</p>
                    </div>
                </div>
                ${items.length === 0 ? html`<p class="pf-field__hint">${get('menu.empty')}</p>` : ''}
                <ol class="cayu-menu__list" role="list">
                    ${items.map((item, index) => this._item(menu, item, index, items.length))}
                </ol>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined"
                        @click="${() => this._change(menu, list => list.push({ labels: {}, pageId: null, url: null }))}">${get('editor.entryAdd')}</button>
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${!this.state.dirty[menu]}"
                        @click="${() => this._save(menu)}">${get('menu.save', { menu: get(`menu.${menu}`) })}</button>
                </div>
            </section>`;
    }

    view() {
        const { loading, message, error } = this.state;
        if (loading) {
            return html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`;
        }
        return html`
            <div class="pf-page pf-page--narrow">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('menu.title')}</h1>
                        <p class="pf-page__subtitle">${get('menu.subtitle')}</p>
                    </div>
                </div>
                <div aria-live="polite">${message ? html`<div class="pf-banner pf-banner--success">${message}</div>` : ''}</div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${MENUS.map(menu => this._menu(menu))}
            </div>
        `;
    }
}

customElements.define('cayu-menu-page', MenuPage);
