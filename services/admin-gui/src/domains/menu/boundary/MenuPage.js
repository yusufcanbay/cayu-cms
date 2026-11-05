import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { baseLanguage, isEasy, pageTitle, siteViews } from '../../../shared/utils/views.js';
import { loadIcons, loadMenu, loadPages, loadSite, saveMenu } from '../../pages/control/PageControl.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { addEntry, canHaveSubEntries, canIndent, canMove, forSaving, indent, indentTarget, levelOf, moveEntry, outdent, parentOf, removeEntry } from '../control/MenuModel.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { MENU, PAGE_STATUS } from '../../../shared/contracts.js';

const MENUS = Object.values(MENU);

/**
 * Main menu and footer: entries point to a page or a link, labels per language, order with ↑ ↓. Entries of the main
 * menu can be sub entries of the main entry above (one level; indent/outdent, a main entry moves with them).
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

    async _load() {
        const [site, pages, main, footer, icons] = await Promise.all([loadSite(), loadPages(), loadMenu(MENU.MAIN), loadMenu(MENU.FOOTER),
            loadIcons()]);
        this._set({ loading: false, site, pages, menus: { MAIN: main, FOOTER: footer }, dirty: {}, icons });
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
            const page = this.state.pages.find(candidate => candidate.id === pageId);
            for (const [view, translation] of Object.entries(page?.translations ?? {})) {
                if (!isEasy(view) && !item.labels[view]) {
                    item.labels[view] = translation.title;
                }
            }
        });
    }

    async _save(menu) {
        this._set({ message: null, error: null });
        const items = forSaving(menu, this.state.menus[menu]);
        try {
            await saveMenu(menu, items);
            this.state.dirty[menu] = false;
            this._set({ message: get('menu.saved', { menu: get(`menu.${menu}`) }) });
        } catch (err) {
            this._set({ error: errorText(err, 'errors.invalidInput') });
        }
    }

    /** Name of an entry in the admin: its label, else the page's title, else the link. */
    _entryName(item) {
        const defaultLanguage = this.state.site.defaultLanguage;
        const page = this.state.pages.find(candidate => candidate.id === item.pageId);
        return item.labels[defaultLanguage]?.trim() || (page ? pageTitle(page, defaultLanguage) : '') || item.url || '…';
    }

    /** The entry leads to a page that is not online: the website leaves it out until the page is published. */
    _isDraft(item) {
        return !!item.pageId && this.state.pages.find(page => page.id === item.pageId)?.status === PAGE_STATUS.DRAFT;
    }

    _item(menu, item, index) {
        const views = siteViews(this.state.site);
        const defaultLanguage = this.state.site.defaultLanguage;
        const id = `cayu-menu-${menu}-${index}`;
        const target = item.pageId ? 'page' : item.url != null ? 'url' : 'page';
        const list = this.state.menus[menu];
        const number = index + 1;
        const level = levelOf(item);
        const parent = level > 0 ? this._entryName(list[parentOf(list, index)]) : null;
        const below = indentTarget(list, index);
        const above = below >= 0 ? this._entryName(list[below]) : '';
        return html`
            <li class="cayu-panel__item ${level > 0 ? `cayu-panel__item--sub cayu-panel__item--level-${level}` : ''}">
                <div class="cayu-panel__item-header">
                    <span class="cayu-panel__item-title">${get('editor.entry', { number })}${parent ? html`
                        <span class="cayu-menu__sub-of">${get('menu.subOf', { main: parent })}</span>` : ''}${this._isDraft(item) ? html`
                        <span class="pf-badge">${get('pages.status.draft')}</span>` : ''}</span>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(list, index, -1)}"
                        aria-label="${get('editor.entryUp', { number })}"
                        @click="${() => this._change(menu, entries => moveEntry(entries, index, -1))}">↑</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(list, index, 1)}"
                        aria-label="${get('editor.entryDown', { number })}"
                        @click="${() => this._change(menu, entries => moveEntry(entries, index, 1))}">↓</button>
                    ${menu === MENU.MAIN && level > 0 ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small"
                            aria-label="${get('menu.outdent', { number })}" title="${get('menu.outdent', { number })}"
                            @click="${() => this._change(menu, entries => outdent(entries, index))}">←</button>` : ''}
                    ${menu === MENU.MAIN ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canIndent(list, index)}"
                            aria-label="${get('menu.indent', { number, main: above })}" title="${get('menu.indent', { number, main: above })}"
                            @click="${() => this._change(menu, entries => indent(entries, index))}">→</button>` : ''}
                    <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                        aria-label="${get('editor.entryRemove', { number })}"
                        @click="${() => this._change(menu, entries => removeEntry(entries, index))}">✕</button>
                </div>
                ${this._isDraft(item) ? html`<p class="pf-hint">${get('menu.notOnline')}</p>` : ''}
                <div class="cayu-menu__row">
                    <div class="pf-field">
                        <label class="pf-field__label" for="${id}-target">${get('menu.target')}</label>
                        <select class="pf-input pf-input--select" id="${id}-target"
                            @change="${(event) => this._change(menu, () => {
                                if (event.target.value === 'url') { item.pageId = null; item.url = item.url ?? ''; } else { item.url = null; }
                            })}">
                            <option value="page" ?selected="${target === 'page'}">${get('menu.page')}</option>
                            <option value="url" ?selected="${target === 'url'}">${get('menu.link')}</option>
                        </select>
                    </div>
                    ${target === 'page' ? html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-page">${get('menu.page')}</label>
                            <select class="pf-input pf-input--select" id="${id}-page" @change="${(event) => this._choosePage(menu, item, event.target.value)}">
                                <option value="" ?selected="${!item.pageId}">—</option>
                                ${this.state.pages.map(page => html`
                                    <option value="${page.id}" ?selected="${page.id === item.pageId}">${pageTitle(page, defaultLanguage)}</option>`)}
                            </select>
                        </div>` : html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-url">${get('menu.link')}</label>
                            <span class="pf-hint" id="${id}-url-hint">${get('fieldHints.url')}</span>
                            <input class="pf-input" id="${id}-url" inputmode="url" aria-describedby="${id}-url-hint" .value="${item.url ?? ''}"
                                @input="${(event) => this._change(menu, () => { item.url = event.target.value; })}">
                        </div>`}
                </div>
                <div class="pf-field">
                    <span class="pf-field__label" id="${id}-icon">${get('fields.icon')}</span>
                    ${iconField({ labelId: `${id}-icon`, set: this.state.icons, value: item.icon,
                        onChange: (name) => this._change(menu, () => { item.icon = name; }) })}
                </div>
                <div class="cayu-menu__labels">
                    ${views.map(view => html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-label-${view}">${get('menu.label', { view: this._viewLabel(view) })}</label>
                            <input class="pf-input" id="${id}-label-${view}" maxlength="100"
                                placeholder="${isEasy(view) ? (item.labels[baseLanguage(view)] ?? '') : ''}"
                                .value="${item.labels[view] ?? ''}"
                                @input="${(event) => this._change(menu, () => { item.labels[view] = event.target.value; })}">
                        </div>`)}
                </div>
                ${menu === MENU.MAIN && level === 0 ? html`
                    <label class="pf-checkbox">
                        <input class="pf-checkbox__input" type="checkbox" .checked="${!!item.button}" aria-describedby="${id}-button-hint"
                            @change="${(event) => this._change(menu, () => { item.button = event.target.checked; })}">
                        <span class="pf-checkbox__box" aria-hidden="true"></span>
                        <span class="pf-checkbox__label">${get('menu.button')}</span>
                    </label>
                    <span class="pf-hint" id="${id}-button-hint">${get('menu.buttonHint')}</span>` : ''}
                ${menu === MENU.MAIN && canHaveSubEntries(list, index) ? html`
                    <button type="button" class="pf-btn pf-btn--text pf-btn--small cayu-menu__add-sub"
                        @click="${() => this._addSub(index)}">+ ${get('menu.addSubTo', { main: this._entryName(item) })}</button>` : ''}
            </li>`;
    }

    /** A new entry below the entry at index (one level deeper); its page is chosen next. */
    _addSub(index) {
        let added;
        this._change(MENU.MAIN, list => { added = addEntry(list, { labels: {}, pageId: null, url: null }, index); });
        this.querySelector(`#cayu-menu-MAIN-${added}-target`)?.focus();
    }

    _menu(menu) {
        const items = this.state.menus[menu];
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-menu-${menu}">
                <div class="pf-section__header">
                    <div class="pf-section__heading">
                        <h2 class="pf-section__title" id="cayu-menu-${menu}">${get(`menu.${menu}`)}</h2>
                        <p class="pf-hint">${get(`menu.${menu}Hint`)}</p>
                    </div>
                </div>
                ${items.length === 0 ? html`<p class="pf-hint">${get('menu.empty')}</p>` : ''}
                <ol class="cayu-menu__list" role="list">
                    ${items.map((item, index) => this._item(menu, item, index))}
                </ol>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined"
                        @click="${() => this._change(menu, list => addEntry(list, { labels: {}, pageId: null, url: null }))}">${get('editor.entryAdd')}</button>
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${!this.state.dirty[menu]}"
                        @click="${() => this._save(menu)}">${get('menu.save', { menu: get(`menu.${menu}`) })}</button>
                </div>
            </section>`;
    }

    view() {
        const { loading, message, error } = this.state;
        if (loading) {
            return spinner();
        }
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('menu.title'), get('menu.subtitle'))}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                ${MENUS.map(menu => this._menu(menu))}
            </div>
        `;
    }
}

customElements.define('cayu-menu-page', MenuPage);
