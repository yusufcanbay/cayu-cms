import { icon } from '../../../../shared/icons.js';
import { attachMenuDrag } from './MenuDrag.js';
import DESIGN_CHOICES from '../../../../../../design-system/design-choices.json' with { type: 'json' };
import { MENU } from '../../../../shared/contracts.js';

/** Class of <body> when the menu is at the side (design-choices.json, set by core): then its entries are dragged up and down. */
const SIDE_NAV = `${DESIGN_CHOICES.nav.class}side`;

/** The name as shown — without text only for screen readers (e.g. "with sub pages" after a main menu entry). */
function visibleName(link) {
    const copy = link.cloneNode(true);
    copy.querySelectorAll('.cayu-visually-hidden').forEach(hidden => hidden.remove());
    return copy.textContent.trim();
}

/**
 * The menus in the preview: their entries named and dragged, "+ entry", the label of this page typed in the menu.
 * Methods of FrameEditor (FrameEditor.js puts them on its prototype): this is the FrameEditor.
 */
export const menuParts = {
    /**
     * Menu entries in the preview: one to another page opens that page in the editor; the entry of this page opens
     * its settings beside the page (only for admins — see options.menu).
     */
    _prepareMenu(doc) {
        doc.querySelectorAll('[data-cayu-menu] a[data-cayu-page]').forEach((link) => {
            const name = visibleName(link);
            const own = link.dataset.cayuPage === this.options.pageId;
            if (own && !this.options.menu) {
                return;
            }
            // a page that is not online: dashed in the preview, and said in words — the website leaves the entry out
            const draft = this.options.drafts?.has(link.dataset.cayuPage) === true;
            const action = this.options.label(own ? 'editor.menuEntry.edit' : 'editor.menuEntry.open', { name });
            const hint = draft ? `${action} · ${this.options.label('editor.menuEntry.draft')}` : action;
            link.title = hint;
            link.setAttribute('aria-label', hint);
            link.classList.toggle('cayu-edit-menu-entry', own);
            link.classList.toggle('cayu-edit-draft', draft);
            const menu = link.closest('[data-cayu-menu]').dataset.cayuMenu;
            link.addEventListener('click', () => {
                this.options.onAction(own ? 'menu-entry' : 'open-page', menu, link.dataset.cayuPage);
            });
            if (own) {
                this._prepareMenuLabel(link, menu);
            }
        });
        if (this.options.menu) {
            doc.querySelectorAll(`[data-cayu-menu="${MENU.MAIN}"] :is(.cayu-nav__list, .cayu-nav__mobile-list, .cayu-panel > .cayu-panel__list)`)
                .forEach(list => this._prepareMenuAdd(list));
            this._prepareMenuMove(doc);
        }
    },

    /**
     * Main entries of the main menu and the tabs of a section are moved like tiles: dragged, or with their arrow buttons
     * (MenuDrag.js) — a tab only among its siblings.
     */
    _prepareMenuMove(doc) {
        const rows = [
            // the menu at the side stands one below the other
            { selector: `[data-cayu-menu="${MENU.MAIN}"] .cayu-nav__list > [data-cayu-menu-entry]`, vertical: doc.body.classList.contains(SIDE_NAV) },
            { selector: `[data-cayu-menu="${MENU.MAIN}"] .cayu-subnav__list > [data-cayu-menu-entry]`, vertical: false },
        ];
        for (const { selector, vertical } of rows) {
            const entries = [...doc.querySelectorAll(selector)];
            if (entries.length < 2) {
                continue;
            }
            attachMenuDrag(doc, entries, {
                vertical,
                label: this.options.label,
                onMove: (entry, before, step) => this.options.onAction('menu-move', MENU.MAIN, { entry, before, step }),
            });
        }
    },

    /** Whether the main menu stands at the side, one entry below the other (else in a row: moved left and right). */
    isMenuAtTheSide() {
        return this.doc?.body?.classList.contains(SIDE_NAV) === true;
    },

    /** The places of the entries after a move (index = old place, see placesAfterMove) — the preview names them by it until it is drawn anew. */
    renumberMenu(places) {
        this.doc?.querySelectorAll('[data-cayu-menu-entry]').forEach((entry) => {
            entry.dataset.cayuMenuEntry = String(places[Number(entry.dataset.cayuMenuEntry)]);
        });
    },

    /** Back on the arrow button of a moved menu entry (keyboard users keep their place). */
    focusMenuMove(position, step) {
        const entry = this.doc?.querySelector(`[data-cayu-menu="${MENU.MAIN}"] :is(.cayu-nav__list, .cayu-subnav__list) > [data-cayu-menu-entry="${position}"]`);
        const button = entry?.querySelector(`.cayu-edit-menu-item__button[data-step="${step}"]`);
        (button && !button.disabled ? button : entry?.querySelector('.cayu-edit-menu-item__button:not(:disabled)'))?.focus();
    },

    /** At the end of the main menu: "+ Seite" — a new page, right away an entry of the menu (only admins, menus are theirs). */
    _prepareMenuAdd(list) {
        const { label } = this.options;
        const item = this.doc.createElement('li');
        item.className = 'cayu-nav__item cayu-edit-menu-add';
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-menu-add__button';
        button.appendChild(this.doc.importNode(icon('plus', 16), true));
        button.append(label('editor.menuAdd.label'));
        button.setAttribute('aria-label', label('editor.menuAdd.hint'));
        button.title = label('editor.menuAdd.hint');
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('menu-add', MENU.MAIN);
        });
        item.appendChild(button);
        list.appendChild(item);
    },

    /**
     * The label of this page's menu entry: typed right there (in the view shown), saved a moment after typing stops.
     * The website's HTML has the label as plain text — it gets a span here, only in the editor. The same entry shown
     * twice (header and phone menu) changes along.
     */
    _prepareMenuLabel(link, menu) {
        const text = [...link.childNodes].find(node => node.nodeType === Node.TEXT_NODE && node.textContent.trim());
        if (!text) {
            return;
        }
        const { label } = this.options;
        const element = this.doc.createElement('span');
        element.className = 'cayu-menu-label cayu-editable';
        link.replaceChild(element, text);
        element.append(text);
        element.setAttribute('contenteditable', 'plaintext-only');
        element.setAttribute('role', 'textbox');
        element.setAttribute('aria-label', label('editor.menuEntry.label'));
        element.title = label('editor.menuEntry.label');
        element.dataset.placeholder = label('editor.menuEntry.label');
        // typing here opens the entry's settings beside the page — without taking the cursor away
        element.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('menu-entry-quiet', menu);
        });
        this._singleLine(element);
        element.addEventListener('input', () => {
            const value = element.innerText.replace(/\s+/g, ' ').trim();
            // the entry's name for screen readers and voice control says what it shows (WCAG 2.5.3)
            const hint = label('editor.menuEntry.edit', { name: value });
            this.doc.querySelectorAll(`[data-cayu-menu="${menu}"] a[data-cayu-page="${link.dataset.cayuPage}"]`).forEach(entry => {
                entry.setAttribute('aria-label', hint);
                entry.title = hint;
                const shown = entry.querySelector('.cayu-menu-label');
                if (shown && shown !== element) {
                    shown.textContent = value;
                }
            });
            this.options.onMenuLabel(menu, value);
        });
    },
};
