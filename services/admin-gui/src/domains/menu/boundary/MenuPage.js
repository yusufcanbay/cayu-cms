import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { baseLanguage, isEasy, pageTitle, siteViews } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { canHaveSubEntries, canIndent, canMove, indentTarget, levelOf, parentOf } from '../entity/MenuModel.js';
import { TARGET_PAGE, TARGET_URL, entryName, leadsToDraft, targetOf } from '../entity/MenuEntries.js';
import { entryAdded, entryChanged, entryIndented, entryMoved, entryOutdented, entryRemoved, labelTyped, pageChosen, targetChosen }
    from '../entity/MenuSlice.js';
import { openMenus, saveMenuOf } from '../control/MenuRequests.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { MENU } from '../../../shared/contracts.js';

const MENUS = Object.values(MENU);
/** Directions of ↑ and ↓ (MenuModel.moveEntry): one place up, one place down. */
const UP = -1;
const DOWN = 1;

/**
 * Main menu and footer: entries point to a page or a link, labels per language, order with ↑ ↓. Entries of the main
 * menu can be sub entries of the main entry above (one level; indent/outdent, a main entry moves with them).
 * Each menu is saved as a whole. The drafts live in the store (entity/MenuSlice.js), the website and the pages in their slices.
 */
class MenuPage extends BaseElement {
    extractState(state) {
        return { ...state.menu, site: state.site.site, pages: state.pages.list };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openMenus());
    }

    /** A new sub entry: the cursor goes to where its page is chosen, once it is drawn. */
    afterViewUpdate() {
        const { added } = this.state;
        if (added && added !== this._focused) {
            this._focused = added;
            this.querySelector(`#cayu-menu-${added.menu}-${added.index}-target`)?.focus();
        }
    }

    _viewLabel(view) {
        const language = baseLanguage(view).toUpperCase();
        return isEasy(view) ? `${language} ${get('views.easy')}` : language;
    }

    _entryName(item) {
        return entryName(item, this.state.pages, this.state.site.defaultLanguage);
    }

    _choosePage(menu, index, pageId) {
        const page = this.state.pages.find(candidate => candidate.id === pageId) ?? null;
        store.dispatch(pageChosen({ menu, index, page }));
    }

    _item(menu, item, index) {
        const views = siteViews(this.state.site);
        const defaultLanguage = this.state.site.defaultLanguage;
        const id = `cayu-menu-${menu}-${index}`;
        const target = targetOf(item);
        const at = { menu, index };
        const list = this.state.menus[menu];
        const number = index + 1;
        const level = levelOf(item);
        let parent = null;
        if (level > 0) {
            parent = this._entryName(list[parentOf(list, index)]);
        }
        const below = indentTarget(list, index);
        let above = '';
        if (below >= 0) {
            above = this._entryName(list[below]);
        }
        const draft = leadsToDraft(item, this.state.pages);
        return html`
            <li class="cayu-panel__item ${level > 0 ? `cayu-panel__item--sub cayu-panel__item--level-${level}` : ''}">
                <div class="cayu-panel__item-header">
                    <span class="cayu-panel__item-title">${get('editor.entry', { number })}${parent ? html`
                        <span class="cayu-menu__sub-of">${get('menu.subOf', { main: parent })}</span>` : ''}${draft ? html`
                        <span class="pf-badge">${get('pages.status.draft')}</span>` : ''}</span>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(list, index, UP)}"
                        aria-label="${get('editor.entryUp', { number })}"
                        @click="${() => store.dispatch(entryMoved({ ...at, direction: UP }))}">↑</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(list, index, DOWN)}"
                        aria-label="${get('editor.entryDown', { number })}"
                        @click="${() => store.dispatch(entryMoved({ ...at, direction: DOWN }))}">↓</button>
                    ${menu === MENU.MAIN && level > 0 ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small"
                            aria-label="${get('menu.outdent', { number })}" title="${get('menu.outdent', { number })}"
                            @click="${() => store.dispatch(entryOutdented(at))}">←</button>` : ''}
                    ${menu === MENU.MAIN ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canIndent(list, index)}"
                            aria-label="${get('menu.indent', { number, main: above })}" title="${get('menu.indent', { number, main: above })}"
                            @click="${() => store.dispatch(entryIndented(at))}">→</button>` : ''}
                    <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                        aria-label="${get('editor.entryRemove', { number })}"
                        @click="${() => store.dispatch(entryRemoved(at))}">✕</button>
                </div>
                ${draft ? html`<p class="pf-hint">${get('menu.notOnline')}</p>` : ''}
                <div class="cayu-menu__row">
                    <div class="pf-field">
                        <label class="pf-field__label" for="${id}-target">${get('menu.target')}</label>
                        <select class="pf-input pf-input--select" id="${id}-target"
                            @change="${(event) => store.dispatch(targetChosen({ ...at, target: event.target.value }))}">
                            <option value="${TARGET_PAGE}" ?selected="${target === TARGET_PAGE}">${get('menu.page')}</option>
                            <option value="${TARGET_URL}" ?selected="${target === TARGET_URL}">${get('menu.link')}</option>
                        </select>
                    </div>
                    ${target === TARGET_PAGE ? html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-page">${get('menu.page')}</label>
                            <select class="pf-input pf-input--select" id="${id}-page" @change="${(event) => this._choosePage(menu, index, event.target.value)}">
                                <option value="" ?selected="${!item.pageId}">—</option>
                                ${this.state.pages.map(page => html`
                                    <option value="${page.id}" ?selected="${page.id === item.pageId}">${pageTitle(page, defaultLanguage)}</option>`)}
                            </select>
                        </div>` : html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-url">${get('menu.link')}</label>
                            <span class="pf-hint" id="${id}-url-hint">${get('fieldHints.url')}</span>
                            <input class="pf-input" id="${id}-url" inputmode="url" aria-describedby="${id}-url-hint" .value="${item.url ?? ''}"
                                @input="${(event) => store.dispatch(entryChanged({ ...at, changes: { url: event.target.value } }))}">
                        </div>`}
                </div>
                <div class="pf-field">
                    <span class="pf-field__label" id="${id}-icon">${get('fields.icon')}</span>
                    ${iconField({ labelId: `${id}-icon`, set: this.state.icons, value: item.icon,
                        onChange: (name) => store.dispatch(entryChanged({ ...at, changes: { icon: name } })) })}
                </div>
                <div class="cayu-menu__labels">
                    ${views.map(view => html`
                        <div class="pf-field">
                            <label class="pf-field__label" for="${id}-label-${view}">${get('menu.label', { view: this._viewLabel(view) })}</label>
                            <input class="pf-input" id="${id}-label-${view}" maxlength="100"
                                placeholder="${isEasy(view) ? (item.labels[baseLanguage(view)] ?? '') : ''}"
                                .value="${item.labels[view] ?? ''}"
                                @input="${(event) => store.dispatch(labelTyped({ ...at, view, label: event.target.value }))}">
                        </div>`)}
                </div>
                ${menu === MENU.MAIN && level === 0 ? html`
                    <label class="pf-checkbox">
                        <input class="pf-checkbox__input" type="checkbox" .checked="${!!item.button}" aria-describedby="${id}-button-hint"
                            @change="${(event) => store.dispatch(entryChanged({ ...at, changes: { button: event.target.checked } }))}">
                        <span class="pf-checkbox__box" aria-hidden="true"></span>
                        <span class="pf-checkbox__label">${get('menu.button')}</span>
                    </label>
                    <span class="pf-hint" id="${id}-button-hint">${get('menu.buttonHint')}</span>` : ''}
                ${menu === MENU.MAIN && canHaveSubEntries(list, index) ? html`
                    <button type="button" class="pf-btn pf-btn--text pf-btn--small cayu-menu__add-sub"
                        @click="${() => store.dispatch(entryAdded({ menu: MENU.MAIN, parent: index }))}">+ ${get('menu.addSubTo', { main: this._entryName(item) })}</button>` : ''}
            </li>`;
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
                        @click="${() => store.dispatch(entryAdded({ menu, parent: null }))}">${get('editor.entryAdd')}</button>
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${!this.state.dirty[menu]}"
                        @click="${() => store.dispatch(saveMenuOf(menu))}">${get('menu.save', { menu: get(`menu.${menu}`) })}</button>
                </div>
            </section>`;
    }

    view() {
        const { loading, saved, error, site } = this.state;
        if (loading) {
            return spinner();
        }
        if (!site) {
            return html`<div class="pf-page pf-page--narrow">${pageHeader(get('menu.title'), get('menu.subtitle'))}${errorBanner(infoText(error))}</div>`;
        }
        let message = null;
        if (saved) {
            message = get('menu.saved', { menu: get(`menu.${saved}`) });
        }
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('menu.title'), get('menu.subtitle'))}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${MENUS.map(menu => this._menu(menu))}
            </div>
        `;
    }
}

customElements.define('cayu-menu-page', MenuPage);
