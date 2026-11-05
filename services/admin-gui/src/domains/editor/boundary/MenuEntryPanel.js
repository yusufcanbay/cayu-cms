import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { pageTitle, siteViews } from '../../../shared/utils/views.js';
import { canHaveSubEntries, canIndent, canMove, childrenOf, indent, indentTarget, levelOf, moveEntry, outdent, parentOf, removeEntry } from '../../menu/control/MenuModel.js';
import { iconField } from '../../../shared/components/IconDialog.js';
import { icon } from '../../../shared/icons.js';
import { MENU, PAGE_STATUS, PAGE_TYPE } from '../../../shared/contracts.js';

/*
 * The menu entry of the open page, edited beside it: labels per language, place in the menu and — for an entry of the
 * main menu above the deepest level — the entries below it (sort, remove, add an existing page, create a new sub page). Every change is
 * saved at once; the whole menu stays under "Menü".
 *
 * ctx: { menu ('MAIN'|'FOOTER'), items (flat list, see MenuModel), entry (the open page's entry), pages, site, icons,
 *        vertical (the menu stands one below the other — the side navigation: up/down instead of left/right),
 *        pageOnline (the open page is on the website), onUnpublish(pageId) (takes a page off the website, it stays a draft),
 *        viewLabel(view), onChange(mutate(list), removed), onAddSub(pageId), onNewSubPage(), onWholeMenu() }
 */
export function menuEntryPanel(ctx) {
    const { menu, items, entry, pages, site, viewLabel } = ctx;
    const index = items.indexOf(entry);
    const defaultLanguage = site.defaultLanguage;
    const name = (item) => item.labels[defaultLanguage]?.trim()
        || pageTitle(pages.find(page => page.id === item.pageId) ?? { translations: {} }, defaultLanguage) || item.url || '…';
    const level = levelOf(entry);
    // an entry whose page is not online: the website leaves it out until the page is published
    const isDraft = (item) => !!item.pageId && pages.find(page => page.id === item.pageId)?.status === PAGE_STATUS.DRAFT;
    const isOnline = (item) => !!item.pageId && pages.find(page => page.id === item.pageId)?.status === PAGE_STATUS.PUBLISHED;
    const children = childrenOf(items, index);
    const target = indentTarget(items, index);
    const above = target >= 0 ? name(items[target]) : '';
    let chosenPage = '';
    return html`
        <div class="cayu-panel__section">
            <p class="pf-hint">${get(`menu.${menu}`)}${level > 0 ? html` · ${get('menu.subOf', { main: name(items[parentOf(items, index)]) })}` : ''}</p>
            ${isDraft(entry) ? html`<p class="pf-hint">${get('menu.notOnline')}</p>` : ''}
            ${siteViews(site).map(view => html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-menu-entry-${view}">${get('menu.label', { view: viewLabel(view) })}</label>
                    <input class="pf-input" id="cayu-menu-entry-${view}" maxlength="100" .value="${entry.labels[view] ?? ''}"
                        @change="${(event) => ctx.onChange(() => { entry.labels[view] = event.target.value.trim(); })}">
                </div>`)}
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-menu-entry-icon">${get('fields.icon')}</span>
                ${iconField({ labelId: 'cayu-menu-entry-icon', set: ctx.icons, value: entry.icon,
                    onChange: (name) => ctx.onChange(() => { entry.icon = name; }) })}
            </div>
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.menuEntry.place')}</h3>
            <div class="cayu-panel__actions">
                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${!canMove(items, index, -1)}"
                    @click="${() => ctx.onChange(list => moveOf(list, entry, -1))}">${ctx.vertical ? '↑' : '←'} ${get(ctx.vertical ? 'editor.menuEntry.up' : 'editor.menuEntry.left')}</button>
                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${!canMove(items, index, 1)}"
                    @click="${() => ctx.onChange(list => moveOf(list, entry, 1))}">${ctx.vertical ? '↓' : '→'} ${get(ctx.vertical ? 'editor.menuEntry.down' : 'editor.menuEntry.right')}</button>
                ${menu === MENU.MAIN && level > 0 ? html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                        @click="${() => ctx.onChange(list => outdentOf(list, entry))}">← ${get('editor.menuEntry.outdent')}</button>` : ''}
                ${menu === MENU.MAIN && canIndent(items, index) ? html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                        @click="${() => ctx.onChange(list => indentOf(list, entry))}">→ ${get('editor.menuEntry.indent', { main: above })}</button>` : ''}
            </div>
        </div>
        ${menu === MENU.MAIN && canHaveSubEntries(items, index) ? html`
            <div class="cayu-panel__section">
                <h3 class="cayu-panel__subtitle">${get('editor.menuEntry.subEntries')}</h3>
                ${children.length === 0 ? html`<p class="pf-hint">${get('editor.menuEntry.noSubEntries')}</p>` : html`
                    <ol class="cayu-menu-entry__subs" role="list">
                        ${children.map(child => html`
                            <li class="cayu-menu-entry__sub">
                                <span class="cayu-menu-entry__sub-name">${name(items[child])}${isDraft(items[child]) ? html`
                                    <span class="pf-badge">${get('pages.status.draft')}</span>` : ''}</span>
                                <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(items, child, -1)}"
                                    aria-label="${get('editor.menuEntry.subUp', { name: name(items[child]) })}"
                                    @click="${() => ctx.onChange(list => moveOf(list, items[child], -1))}">↑</button>
                                <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(items, child, 1)}"
                                    aria-label="${get('editor.menuEntry.subDown', { name: name(items[child]) })}"
                                    @click="${() => ctx.onChange(list => moveOf(list, items[child], 1))}">↓</button>
                                ${isOnline(items[child]) ? html`
                                    <button type="button" class="pf-icon-btn pf-icon-btn--small"
                                        aria-label="${get('editor.menuEntry.subUnpublish', { name: name(items[child]) })}"
                                        title="${get('editor.menuEntry.subUnpublish', { name: name(items[child]) })}"
                                        @click="${() => ctx.onUnpublish(items[child].pageId)}">${icon('arrow-back-up', 16)}</button>` : ''}
                                <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                                    aria-label="${get('editor.menuEntry.subRemove', { name: name(items[child]) })}"
                                    @click="${() => ctx.onChange(list => removeOf(list, items[child]))}">✕</button>
                            </li>`)}
                    </ol>`}
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-menu-entry-add">${get('editor.menuEntry.addPage')}</label>
                    <div class="cayu-menu-entry__add">
                        <select class="pf-input pf-input--select" id="cayu-menu-entry-add" @change="${(event) => { chosenPage = event.target.value; }}">
                            <option value="">—</option>
                            ${pages.filter(page => page.type === PAGE_TYPE.PAGE && !items.some(item => item.pageId === page.id)).map(page => html`
                                <option value="${page.id}">${pageTitle(page, defaultLanguage)}</option>`)}
                        </select>
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                            @click="${() => { if (chosenPage) { ctx.onAddSub(chosenPage); } }}">${get('editor.menuEntry.add')}</button>
                    </div>
                </div>
                <button type="button" class="pf-btn pf-btn--outlined" @click="${() => ctx.onNewSubPage()}">
                    + ${get('editor.menuEntry.newSubPage', { main: name(entry) })}</button>
            </div>` : ''}
        <div class="cayu-panel__section">
            ${ctx.pageOnline ? html`
                <button type="button" class="pf-btn pf-btn--text" @click="${() => ctx.onUnpublish(entry.pageId)}">
                    ${icon('arrow-back-up')} ${get('editor.unpublish')}</button>` : ''}
            <button type="button" class="pf-btn pf-btn--text pf-btn--danger"
                @click="${() => ctx.onChange(list => removeOf(list, entry), true)}">${get('editor.menuEntry.remove')}</button>
            <button type="button" class="pf-btn pf-btn--text" @click="${() => ctx.onWholeMenu()}">${get('editor.menuEntry.wholeMenu')}</button>
        </div>
    `;
}

// entries are found by identity: the list may have changed since the panel was drawn
const moveOf = (list, entry, direction) => moveEntry(list, list.indexOf(entry), direction);
const indentOf = (list, entry) => indent(list, list.indexOf(entry));
const outdentOf = (list, entry) => outdent(list, list.indexOf(entry));
const removeOf = (list, entry) => removeEntry(list, list.indexOf(entry));
