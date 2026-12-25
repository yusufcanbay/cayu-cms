import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { baseLanguage, isEasy, pageTitle, siteViews } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { UnsavedGuard } from '../../../shared/components/UnsavedGuard.js';
import { canHaveSubEntries, canIndent, canMove, indentTarget, levelOf, parentOf } from '../entity/MenuModel.js';
import { TARGET_PAGE, TARGET_URL, entryName, leadsToDraft, targetOf } from '../entity/MenuEntries.js';
import { entryAdded, entryChanged, entryIndented, entryMoved, entryOutdented, entryRemoved, hasUnsavedMenu, labelTyped, pageChosen, targetChosen }
    from '../entity/MenuSlice.js';
import { openMenus, saveMenuOf } from '../control/MenuRequests.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { MENU } from '../../../shared/contracts.js';

// only the main menu: the footer is edited in the editor, where it is seen (ticket #45)
const MENUS = [MENU.MAIN];
/** Directions of ↑ and ↓ (MenuModel.moveEntry): one place up, one place down. */
const UP = -1;
const DOWN = 1;

/**
 * The main menu: entries point to a page or a link, labels per language, order with ↑ ↓. Entries of the main
 * menu can be sub entries of the main entry above (one level; indent/outdent, a main entry moves with them).
 * Each menu is saved as a whole; leaving with changes not saved asks first. The drafts live in the store (entity/MenuSlice.js), the website and the pages in their slices.
 */
class MenuPage extends BaseElement {
    constructor() {
        super();
        this._guard = new UnsavedGuard(() => hasUnsavedMenu(store.getState().menu));
    }

    extractState(state) {
        return { ...state.menu, site: state.site.site, pages: state.pages.list };
    }

    connectedCallback() {
        super.connectedCallback();
        this._guard.start();
        store.dispatch(openMenus());
    }

    disconnectedCallback() {
        this._guard.stop();
        super.disconnectedCallback();
    }

    onBeforeLeave(_location, commands) {
        return this._guard.beforeLeave(commands);
    }

    /** A new sub entry: the cursor goes to where its page is chosen, once it is drawn. */
    afterViewUpdate() {
        const { added } = this.state;
        if (added && added !== this._focused) {
            this._focused = added;
            this.querySelector(`#cayu-menu-${added.menu}-${added.index}-target`)?.focus();
        }
    }

    /** An entry goes up, down, in or out: the focus stays on the same button of the same entry, wherever that is now. */
    _move(change, action) {
        store.dispatch(change);
        this.triggerViewUpdate();
        this._focusButton(this.state.moved, action);
    }

    /** The entry is gone: the focus goes to the one now in its place, else to the last, else to "add". */
    _remove(menu, index) {
        store.dispatch(entryRemoved({ menu, index }));
        this.triggerViewUpdate();
        const last = this.state.menus[menu].length - 1;
        if (last < 0) {
            this.querySelector('[data-action="add"]').focus();
            return;
        }
        this._focusButton({ menu, index: Math.min(index, last) }, 'remove');
    }

    /** A button of an entry gets the focus — where it is locked or missing (the first goes no further up), the next one that works. */
    _focusButton({ menu, index }, action) {
        const buttons = this.querySelector(`#cayu-menu-${menu}-${index}`);
        const wanted = buttons.querySelector(`[data-action="${action}"]:not([disabled])`);
        (wanted ?? buttons.querySelector('[data-action]:not([disabled])')).focus();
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
                <div class="cayu-panel__item-header" id="${id}">
                    <span class="cayu-panel__item-title">${get('editor.entry', { number })}${parent ? html`
                        <span class="cayu-menu__sub-of">${get('menu.subOf', { main: parent })}</span>` : ''}${draft ? html`
                        <span class="pf-badge">${get('pages.status.draft')}</span>` : ''}</span>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" data-action="up" ?disabled="${!canMove(list, index, UP)}"
                        aria-label="${get('editor.entryUp', { number })}"
                        @click="${() => this._move(entryMoved({ ...at, direction: UP }), 'up')}">↑</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" data-action="down" ?disabled="${!canMove(list, index, DOWN)}"
                        aria-label="${get('editor.entryDown', { number })}"
                        @click="${() => this._move(entryMoved({ ...at, direction: DOWN }), 'down')}">↓</button>
                    ${menu === MENU.MAIN && level > 0 ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" data-action="outdent"
                            aria-label="${get('menu.outdent', { number })}" title="${get('menu.outdent', { number })}"
                            @click="${() => this._move(entryOutdented(at), 'outdent')}">←</button>` : ''}
                    ${menu === MENU.MAIN ? html`
                        <button type="button" class="pf-icon-btn pf-icon-btn--small" data-action="indent" ?disabled="${!canIndent(list, index)}"
                            aria-label="${get('menu.indent', { number, main: above })}" title="${get('menu.indent', { number, main: above })}"
                            @click="${() => this._move(entryIndented(at), 'indent')}">→</button>` : ''}
                    <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger" data-action="remove"
                        aria-label="${get('editor.entryRemove', { number })}"
                        @click="${() => this._remove(menu, index)}">✕</button>
                </div>
                ${draft ? html`<p class="pf-hint">${get('menu.notOnline')}</p>` : ''}
                <div class="cayu-menu__row">
                    <cayu-select control-id="${id}-target" .label="${get('menu.target')}" .value="${target}"
                        .options="${[{ value: TARGET_PAGE, label: get('menu.page') }, { value: TARGET_URL, label: get('menu.link') }]}"
                        @field-change="${(event) => store.dispatch(targetChosen({ ...at, target: event.detail.value }))}"></cayu-select>
                    ${target === TARGET_PAGE ? html`
                        <cayu-select control-id="${id}-page" .label="${get('menu.page')}" .value="${item.pageId ?? ''}"
                            .options="${[{ value: '', label: '—' }, ...this.state.pages.map(page => ({ value: page.id, label: pageTitle(page, defaultLanguage) }))]}"
                            @field-change="${(event) => this._choosePage(menu, index, event.detail.value)}"></cayu-select>` : html`
                        <cayu-input control-id="${id}-url" inputmode="url" .label="${get('menu.link')}" .hint="${get('fieldHints.url')}" .value="${item.url ?? ''}"
                            @field-change="${(event) => store.dispatch(entryChanged({ ...at, changes: { url: event.detail.value } }))}"></cayu-input>`}
                </div>
                <div class="pf-field">
                    <span class="pf-field__label" id="${id}-icon">${get('fields.icon')}</span>
                    ${iconField({ labelId: `${id}-icon`, set: this.state.icons, value: item.icon,
                        onChange: (name) => store.dispatch(entryChanged({ ...at, changes: { icon: name } })) })}
                </div>
                <div class="cayu-menu__labels">
                    ${views.map(view => html`
                        <cayu-input control-id="${id}-label-${view}" maxlength="100" .label="${get('menu.label', { view: this._viewLabel(view) })}"
                            .placeholder="${isEasy(view) ? (item.labels[baseLanguage(view)] ?? '') : ''}" .value="${item.labels[view] ?? ''}"
                            @field-change="${(event) => store.dispatch(labelTyped({ ...at, view, label: event.detail.value }))}"></cayu-input>`)}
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
                    <button type="button" class="pf-btn pf-btn--outlined" data-action="add"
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
