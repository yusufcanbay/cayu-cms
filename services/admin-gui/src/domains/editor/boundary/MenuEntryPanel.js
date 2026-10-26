import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { pageTitle, siteViews } from '../../../shared/utils/views.js';
import { canIndent, canMove, indent, mainOf, moveEntry, outdent, removeEntry } from '../../menu/control/MenuModel.js';
import { iconField } from '../../../shared/components/IconDialog.js';

/*
 * The menu entry of the open page, edited beside it: labels per language, place in the menu and — for a main entry
 * of the main menu — its sub entries (sort, remove, add an existing page, create a new sub page). Every change is
 * saved at once; the whole menu stays under "Menü".
 *
 * ctx: { menu ('MAIN'|'FOOTER'), items (flat list, see MenuModel), entry (the open page's entry), pages, site, icons,
 *        viewLabel(view), onChange(mutate(list), removed), onAddSub(pageId), onNewSubPage(), onWholeMenu() }
 */
export function menuEntryPanel(ctx) {
    const { menu, items, entry, pages, site, viewLabel } = ctx;
    const index = items.indexOf(entry);
    const defaultLanguage = site.defaultLanguage;
    const name = (item) => item.labels[defaultLanguage]?.trim()
        || pageTitle(pages.find(p => p.id === item.pageId) ?? { translations: {} }, defaultLanguage) || item.url || '…';
    const children = [];
    for (let i = index + 1; !entry.sub && items[i]?.sub; i++) {
        children.push(i);
    }
    const above = index > 0 ? name(items[mainOf(items, index - 1)]) : '';
    let chosenPage = '';
    return html`
        <div class="cayu-panel__section">
            <p class="pf-field__hint">${get(`menu.${menu}`)}${entry.sub ? html` · ${get('menu.subOf', { main: name(items[mainOf(items, index)]) })}` : ''}</p>
            ${siteViews(site).map(view => html`
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-menu-entry-${view}">${get('menu.label', { view: viewLabel(view) })}</label>
                    <input class="pf-input" id="cayu-menu-entry-${view}" maxlength="100" .value="${entry.labels[view] ?? ''}"
                        @change="${(e) => ctx.onChange(() => { entry.labels[view] = e.target.value.trim(); })}">
                </div>`)}
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-menu-entry-icon">${get('fields.icon')}</span>
                ${iconField({ labelId: 'cayu-menu-entry-icon', icons: ctx.icons, value: entry.icon,
                    onChange: (name) => ctx.onChange(() => { entry.icon = name; }) })}
            </div>
        </div>
        <div class="cayu-panel__section">
            <h3 class="cayu-panel__subtitle">${get('editor.menuEntry.place')}</h3>
            <div class="cayu-panel__actions">
                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${!canMove(items, index, -1)}"
                    @click="${() => ctx.onChange(list => moveOf(list, entry, -1))}">↑ ${get('editor.menuEntry.up')}</button>
                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${!canMove(items, index, 1)}"
                    @click="${() => ctx.onChange(list => moveOf(list, entry, 1))}">↓ ${get('editor.menuEntry.down')}</button>
                ${menu === 'MAIN' && entry.sub ? html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                        @click="${() => ctx.onChange(list => outdentOf(list, entry))}">← ${get('editor.menuEntry.outdent')}</button>` : ''}
                ${menu === 'MAIN' && canIndent(items, index) ? html`
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                        @click="${() => ctx.onChange(list => indentOf(list, entry))}">→ ${get('editor.menuEntry.indent', { main: above })}</button>` : ''}
            </div>
        </div>
        ${menu === 'MAIN' && !entry.sub ? html`
            <div class="cayu-panel__section">
                <h3 class="cayu-panel__subtitle">${get('editor.menuEntry.subEntries')}</h3>
                ${children.length === 0 ? html`<p class="pf-field__hint">${get('editor.menuEntry.noSubEntries')}</p>` : html`
                    <ol class="cayu-menu-entry__subs" role="list">
                        ${children.map(i => html`
                            <li class="cayu-menu-entry__sub">
                                <span class="cayu-menu-entry__sub-name">${name(items[i])}</span>
                                <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(items, i, -1)}"
                                    aria-label="${get('editor.menuEntry.subUp', { name: name(items[i]) })}"
                                    @click="${() => ctx.onChange(list => moveOf(list, items[i], -1))}">↑</button>
                                <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${!canMove(items, i, 1)}"
                                    aria-label="${get('editor.menuEntry.subDown', { name: name(items[i]) })}"
                                    @click="${() => ctx.onChange(list => moveOf(list, items[i], 1))}">↓</button>
                                <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger"
                                    aria-label="${get('editor.menuEntry.subRemove', { name: name(items[i]) })}"
                                    @click="${() => ctx.onChange(list => list.splice(list.indexOf(items[i]), 1))}">✕</button>
                            </li>`)}
                    </ol>`}
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-menu-entry-add">${get('editor.menuEntry.addPage')}</label>
                    <div class="cayu-menu-entry__add">
                        <select class="pf-input pf-input--select" id="cayu-menu-entry-add" @change="${(e) => { chosenPage = e.target.value; }}">
                            <option value="">—</option>
                            ${pages.filter(p => p.type === 'PAGE' && !items.some(item => item.pageId === p.id)).map(p => html`
                                <option value="${p.id}">${pageTitle(p, defaultLanguage)}</option>`)}
                        </select>
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small"
                            @click="${() => { if (chosenPage) { ctx.onAddSub(chosenPage); } }}">${get('editor.menuEntry.add')}</button>
                    </div>
                </div>
                <button type="button" class="pf-btn pf-btn--outlined" @click="${() => ctx.onNewSubPage()}">
                    + ${get('editor.menuEntry.newSubPage', { main: name(entry) })}</button>
            </div>` : ''}
        <div class="cayu-panel__section">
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
