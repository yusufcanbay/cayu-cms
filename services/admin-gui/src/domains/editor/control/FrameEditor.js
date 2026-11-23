import { fieldSchema, readValue } from './EditorModel.js';
import { icon } from '../../../shared/icons.js';
import { attachResize } from './ResizeHandle.js';
import { attachCrop, CENTER, MIN_ZOOM } from './CropHandle.js';
import { attachMenuDrag } from './MenuDrag.js';
import DESIGN_CHOICES from '../../../../../design-system/design-choices.json' with { type: 'json' };
import { createRichToolbar, pastePlain, pasteRich, runCommand, shortcut, updateToolbar } from '../../../shared/utils/richText.js';
import { CROP_FIELD, FIELD_KIND, MENU, SITE_PART } from '../../../shared/contracts.js';

/** Class of <body> when the menu is at the side (design-choices.json, set by core): then its entries are dragged up and down. */
const SIDE_NAV = `${DESIGN_CHOICES.nav.class}side`;

/** Components whose entries stand side by side: their arrows point left and right. */
const SIDE_BY_SIDE = new Set(['cards', 'team', 'gallery']);

/*
 * Makes the preview inside the iframe editable. The iframe shows the real theme output with markers
 * (data-cayu-block, data-cayu-field); this class adds contenteditable, a toolbar per component, a small
 * toolbar for formatted text and the marks for missing texts. The iframe is same-origin (srcdoc), so no
 * script runs inside it — everything is attached from here.
 *
 * Callbacks: onChange(blockId, path, value), onAction(action, blockId), onMove(blockId, insertAt),
 * onOption(blockId, name, value), onPageField(name, value), onPageDate(iso), onSiteName(name),
 * onLink(currentAddress) → Promise<url|{ href, text }|''|null>
 */
export class FrameEditor {

    /**
     * @param {HTMLIFrameElement} frame
     * @param {object} options { schemas, blocks, view, missing, notices, label(key, values), onChange, onAction, onMove, onLink }
     */
    constructor(frame, options) {
        this.frame = frame;
        this.options = options;
    }

    get doc() {
        return this.frame.contentDocument;
    }

    attach() {
        const doc = this.doc;
        const link = doc.createElement('link');
        link.rel = 'stylesheet';
        link.href = '/admin/css/editor-frame.css';
        doc.head.appendChild(link);

        FrameEditor.stayInPreview(doc);

        doc.querySelectorAll('[data-cayu-block]').forEach((element, index, all) => this._prepareBlock(element, index, all.length));
        this._preparePosts(doc);
        this._preparePageFields(doc);
        this._preparePageDate(doc);
        this._prepareSite(doc);
        this._prepareMenu(doc);
        this._prepareDrop();
        this._createRichToolbar();
        this.markMissing(this.options.missing);
        this.markNotices(this.options.notices);
    }

    /**
     * The preview is not for navigating — links must not leave the editor, forms not send; FAQ entries stay open.
     * The menu button still opens, so every menu entry can be reached (sub pages also as tabs of their section);
     * in the panel menu also the arrows that open the sub entries.
     */
    static stayInPreview(doc) {
        doc.addEventListener('click', (event) => {
            if (event.target.closest('a, summary:not(.cayu-nav__toggle, .cayu-panel__open)')) {
                event.preventDefault();
            }
        }, true);
        doc.addEventListener('submit', (event) => event.preventDefault(), true);
    }

    /** Posts in a list (latest posts) are not texts of this page — their link opens the post in the editor. */
    _preparePosts(doc) {
        doc.querySelectorAll('a[data-cayu-post]').forEach((link) => {
            const hint = this.options.label('editor.editPost', { title: link.textContent.trim() });
            link.title = hint;
            link.setAttribute('aria-label', hint);
            link.addEventListener('click', () => {
                this.options.onAction('post', link.closest('[data-cayu-block]')?.dataset.cayuBlock, link.dataset.cayuPost);
            });
        });
    }

    /**
     * Texts of the page itself, typed where they show — e.g. the short text below a post's title (it also appears in
     * the list of posts). One line of plain text.
     */
    _preparePageFields(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-page-field]').forEach((element) => {
            const name = element.dataset.cayuPageField;
            const fieldLabel = label(`editor.pageField.${name}`);
            element.setAttribute('contenteditable', 'plaintext-only');
            element.setAttribute('role', 'textbox');
            element.setAttribute('aria-label', fieldLabel);
            element.setAttribute('spellcheck', 'true');
            element.dataset.placeholder = fieldLabel;
            element.classList.add('cayu-editable');
            this._singleLine(element);
            element.addEventListener('input', () => {
                const value = element.innerText.replace(/\s+/g, ' ').trim();
                this.options.onPageField(name, value);
            });
        });
    }

    /**
     * The date of a post below its title: a click (or Enter) opens the browser's calendar right there; the chosen date
     * is saved. A draft without a date says when it gets one.
     */
    _preparePageDate(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-page-date]').forEach((element) => {
            const current = element.dataset.cayuPageDate;
            const text = element.textContent.trim();
            element.setAttribute('role', 'button');
            element.setAttribute('tabindex', '0');
            element.setAttribute('aria-label', current ? label('editor.changeDate', { date: text }) : label('editor.pageField.postDate'));
            element.dataset.placeholder = label('editor.pageField.postDate');
            element.classList.add('cayu-editable', 'cayu-edit-date');
            const picker = doc.createElement('input');
            picker.type = 'date';
            picker.className = 'cayu-edit-date__picker';
            picker.value = current;
            picker.tabIndex = -1;
            picker.setAttribute('aria-hidden', 'true');
            element.after(picker);
            picker.addEventListener('change', () => {
                if (picker.value) {
                    this.options.onPageDate(picker.value);
                }
            });
            const open = (event) => {
                event.preventDefault();
                try {
                    picker.showPicker();
                } catch {
                    picker.focus();
                }
            };
            element.addEventListener('click', open);
            element.addEventListener('keydown', (event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                    open(event);
                }
            });
        });
    }

    /**
     * Name and logo of the website in the header, the short text of the footer with columns: typed right there, a
     * click on the logo (or "+ Logo") chooses another — for admins (the settings of the website are theirs); for others
     * header and footer stay as they are.
     */
    _prepareSite(doc) {
        const { label } = this.options;
        doc.querySelectorAll('[data-cayu-site]').forEach((element) => {
            const what = element.dataset.cayuSite;
            if (!this.options.menu) {
                if (!element.matches('img, .cayu-header__name') && !(element.matches('.cayu-footer__text') && element.textContent.trim())) {
                    element.remove();
                }
                return;
            }
            if (what === SITE_PART.FOOTER_TEXT) {
                this._prepareFooterText(element);
                return;
            }
            if (what === SITE_PART.NAME) {
                element.setAttribute('contenteditable', 'plaintext-only');
                element.setAttribute('role', 'textbox');
                element.setAttribute('aria-label', label('editor.site.name'));
                element.title = label('editor.site.name');
                element.dataset.placeholder = label('editor.site.name');
                element.classList.add('cayu-editable');
                element.addEventListener('click', (event) => event.preventDefault());
                this._singleLine(element);
                element.addEventListener('input', () => {
                    const value = element.innerText.replace(/\s+/g, ' ').trim();
                    if (value) {
                        this.options.onSiteName(value);
                    }
                });
                return;
            }
            // SITE_PART.LOGO: the image, or the place for one
            const text = label(element.matches('img') ? 'editor.site.changeLogo' : 'editor.site.addLogo');
            element.title = text;
            element.classList.add('cayu-edit-logo');
            if (!element.matches('img')) {
                element.textContent = `+ ${label('editor.site.logo')}`;
            }
            this._actAsButton(element, text, () => this.options.onAction('logo'));
        });
    }

    /** The short text of the footer: a few lines of plain text, saved for this language view. */
    _prepareFooterText(element) {
        const { label } = this.options;
        element.setAttribute('contenteditable', 'plaintext-only');
        element.setAttribute('role', 'textbox');
        element.setAttribute('aria-multiline', 'true');
        element.setAttribute('aria-label', label('editor.site.footerText'));
        element.title = label('editor.site.footerText');
        element.dataset.placeholder = label('editor.site.footerTextPlaceholder');
        element.classList.add('cayu-editable');
        element.addEventListener('paste', (event) => pastePlain(this.doc, event, false));
        element.addEventListener('input', () => {
            const value = element.innerText.replace(/\n{3,}/g, '\n\n').trim();
            this.options.onSiteFooterText(value);
        });
    }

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
    }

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
                onMove: (from, before, step) => this.options.onAction('menu-move', MENU.MAIN, { from, before, step }),
            });
        }
    }

    /** Whether the main menu stands at the side, one entry below the other (else in a row: moved left and right). */
    isMenuAtTheSide() {
        return this.doc?.body?.classList.contains(SIDE_NAV) === true;
    }

    /** Back on the arrow button of a moved menu entry (keyboard users keep their place). */
    focusMenuMove(position, step) {
        const entry = this.doc?.querySelector(`[data-cayu-menu="${MENU.MAIN}"] :is(.cayu-nav__list, .cayu-subnav__list) > [data-cayu-menu-entry="${position}"]`);
        const button = entry?.querySelector(`.cayu-edit-menu-item__button[data-step="${step}"]`);
        (button && !button.disabled ? button : entry?.querySelector('.cayu-edit-menu-item__button:not(:disabled)'))?.focus();
    }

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
    }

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
    }

    _prepareBlock(element, index, count) {
        const { schemas, label } = this.options;
        const blockId = element.dataset.cayuBlock;
        const type = element.dataset.cayuType;
        const schema = schemas[type];
        const name = schema ? label(`components.${type}`) : label('editor.unknownComponent');
        if (!schema) {
            element.dataset.unknownLabel = label('editor.unknownComponentHint', { type });
        }

        const toolbar = this.doc.createElement('div');
        toolbar.className = 'cayu-edit-toolbar';
        toolbar.setAttribute('role', 'toolbar');
        toolbar.setAttribute('aria-label', label('editor.componentToolbar', { name }));
        toolbar.appendChild(this._createGrip(element, blockId));
        const nameTag = this.doc.createElement('span');
        nameTag.className = 'cayu-edit-toolbar__name';
        nameTag.textContent = name;
        toolbar.appendChild(nameTag);
        const actions = [
            ['up', 'arrow-up', index > 0],
            ['down', 'arrow-down', index < count - 1],
            ['settings', 'settings', Boolean(schema)],
            ['insert', 'plus', true],
            ['delete', 'trash', true],
        // no ⚙ when the panel would be empty: everything of some blocks (opening hours) is edited in the page
        ].filter(([action]) => action !== 'settings' || !schema || (this.options.hasPanel?.(blockId) ?? true));
        for (const [action, iconName, enabled] of actions) {
            const button = this.doc.createElement('button');
            button.type = 'button';
            button.className = `cayu-edit-toolbar__button cayu-edit-toolbar__button--${action}`;
            button.appendChild(this._icon(iconName));
            button.disabled = !enabled;
            button.setAttribute('aria-label', label(`editor.action.${action}`, { name }));
            button.title = label(`editor.action.${action}`, { name });
            button.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                this.options.onAction(action, blockId);
            });
            toolbar.appendChild(button);
        }
        element.prepend(toolbar);

        if (!schema) {
            return;
        }
        const block = this.options.blocks.find(candidate => candidate.id === blockId);
        element.querySelectorAll('[data-cayu-field]').forEach(field => this._prepareField(field, block, schema));
        element.querySelectorAll('[data-cayu-resize]').forEach(target => this._prepareResize(element, target, block, schema));
        element.querySelectorAll('[data-cayu-crop]').forEach(image => this._prepareCrop(image, block, schema));
        element.querySelectorAll('[data-cayu-rating]').forEach(stars => this._prepareRating(stars, block));
        element.querySelectorAll('[data-cayu-link]').forEach(link => this._prepareLink(link, block));
        element.querySelectorAll('[data-cayu-form-edit]').forEach(place => this._prepareFormEdit(place, block));
        element.querySelectorAll('[data-cayu-item]').forEach(item => this._prepareItem(item, block));
        element.querySelectorAll('[data-cayu-item-add]').forEach(place => this._prepareItemAdd(place, block));
        const entries = [...element.querySelectorAll('[data-cayu-entry]')];
        entries.forEach((entry, index) => this._prepareEntry(entry, block, index, entries.length));
        element.querySelectorAll('[data-cayu-entry-add]').forEach(place => this._prepareEntryAdd(place, block));
    }

    /** An entry whose texts are typed in the page (a question of the FAQ): small buttons to move it and remove it. */
    _prepareEntry(entry, block, index, count) {
        const path = entry.dataset.cayuEntry;
        const { label } = this.options;
        entry.classList.add('cayu-edit-entry');
        const tools = this.doc.createElement('span');
        tools.className = 'cayu-edit-entry__tools';
        // side by side (cards, team, gallery): earlier is to the left, later to the right
        const sideBySide = SIDE_BY_SIDE.has(block.type);
        for (const [action, iconName, enabled] of [['entry-up', sideBySide ? 'arrow-left' : 'arrow-up', index > 0],
            ['entry-down', sideBySide ? 'arrow-right' : 'arrow-down', index < count - 1], ['entry-remove', 'x', true]]) {
            const button = this.doc.createElement('button');
            button.type = 'button';
            button.className = 'cayu-edit-entry__button';
            button.disabled = !enabled;
            button.setAttribute('aria-label', label(`editor.inlineEntry.${block.type}.${action.replace('entry-', '')}`, { number: index + 1 }));
            button.title = button.getAttribute('aria-label');
            button.appendChild(this.doc.importNode(icon(iconName, 16), true));
            button.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                this.options.onAction(action, block.id, path);
            });
            tools.appendChild(button);
        }
        entry.prepend(tools);
    }

    /** Below such a list: a button that adds an empty entry — its first text gets the cursor. */
    _prepareEntryAdd(place, block) {
        const list = place.dataset.cayuEntryAdd;
        const text = this.options.label(`editor.inlineEntry.${block.type}.add`);
        this._addButton(place, text, () => this.options.onAction('entry-add', block.id, list));
    }

    /** The cursor into the first text of an entry (e.g. the new question). */
    focusEntry(blockId, path) {
        this.doc?.querySelector(`[data-cayu-block="${blockId}"] [data-cayu-entry="${path}"] [contenteditable]`)?.focus();
    }

    /**
     * An entry of a list shown in the page (a row of the opening hours): a click on it — or on its pencil, for the
     * keyboard — opens its fields in a dialog.
     */
    _prepareItem(item, block) {
        const path = item.dataset.cayuItem;
        const name = item.textContent.replace(/\s+/g, ' ').trim();
        const text = this.options.label('editor.item.edit', { name });
        item.classList.add('cayu-edit-item');
        item.title = text;
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-item__button';
        button.setAttribute('aria-label', text);
        button.appendChild(this.doc.importNode(icon('pencil', 18), true));
        (item.lastElementChild ?? item).appendChild(button);
        item.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('item', block.id, path);
        });
    }

    /** Below a list shown in the page: a button that adds an entry and opens it. */
    _prepareItemAdd(place, block) {
        const list = place.dataset.cayuItemAdd;
        const text = this.options.label(`editor.item.add.${list}`);
        this._addButton(place, text, () => this.options.onAction('item-add', block.id, list));
    }

    /**
     * Stars of a rating: a click on a star sets that many, on the current one again clears the rating. For the keyboard
     * a slider (arrow keys, Home/End, Delete clears).
     */
    _prepareRating(stars, block) {
        const name = stars.dataset.cayuRating;
        const { label } = this.options;
        const icons = [...stars.querySelectorAll('svg')];
        let value = Number(block.data?.[name] ?? 0);
        stars.removeAttribute('aria-hidden');
        stars.setAttribute('role', 'slider');
        stars.setAttribute('tabindex', '0');
        stars.setAttribute('aria-label', label(`fields.${name}`));
        stars.setAttribute('aria-valuemin', '0');
        stars.setAttribute('aria-valuemax', String(icons.length));
        stars.classList.add('cayu-edit-rating');
        const show = (next) => {
            value = Math.max(0, Math.min(icons.length, next));
            icons.forEach((icon, index) => icon.classList.toggle('cayu-quote__star--empty', index >= value));
            stars.setAttribute('aria-valuenow', String(value));
            stars.setAttribute('aria-valuetext', label('editor.rating', { count: value }));
            this.options.onChange(block.id, name, value || null);
        };
        stars.setAttribute('aria-valuenow', String(value));
        stars.setAttribute('aria-valuetext', label('editor.rating', { count: value }));
        stars.addEventListener('click', (event) => {
            const icon = event.target.closest('svg');
            if (icon) {
                const chosen = icons.indexOf(icon) + 1;
                show(chosen === value ? 0 : chosen);
            }
        });
        stars.addEventListener('keydown', (event) => {
            const next = { ArrowRight: value + 1, ArrowUp: value + 1, ArrowLeft: value - 1, ArrowDown: value - 1,
                Home: 1, End: icons.length, Delete: 0, Backspace: 0 }[event.key];
            if (next !== undefined) {
                event.preventDefault();
                show(next);
            }
        });
    }

    /** An element whose width is a number option gets a handle to drag it (ResizeHandle.js). */
    _prepareResize(element, target, block, schema) {
        const name = target.dataset.cayuResize;
        const field = schema.options?.[name];
        if (!field?.step) {
            return;
        }
        const { label } = this.options;
        attachResize(this.doc, element, target, {
            value: block.options?.[name] ?? field.default,
            min: field.min,
            max: field.max,
            step: field.step,
            label: label(`fields.${name}`),
            valueText: (value) => label(`fieldUnits.${name}`, { value }),
            onCommit: (value) => this.options.onOption(block.id, name, value),
        });
    }

    /**
     * An image whose section can be chosen: dragged to move it, zoomed below it (CropHandle.js). The middle of the
     * whole image is not saved — the fields stay empty.
     */
    _prepareCrop(image, block, schema) {
        const path = image.dataset.cayuCrop;
        if (!fieldSchema(schema, `${path}${CROP_FIELD.CROP_ZOOM}`)) {
            return;
        }
        const { view, label } = this.options;
        const read = (part, fallback) => Number(readValue(block, schema, `${path}${part}`, view) ?? fallback);
        attachCrop(this.doc, image, {
            value: { x: read(CROP_FIELD.CROP_X, CENTER), y: read(CROP_FIELD.CROP_Y, CENTER), zoom: read(CROP_FIELD.CROP_ZOOM, MIN_ZOOM) },
            label,
            onCommit: ({ x: cropX, y: cropY, zoom }) => {
                const whole = cropX === CENTER && cropY === CENTER && zoom === MIN_ZOOM;
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_X}`, whole ? null : cropX);
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_Y}`, whole ? null : cropY);
                this.options.onChange(block.id, `${path}${CROP_FIELD.CROP_ZOOM}`, whole ? null : zoom);
            },
        });
    }

    /** Back on the resize handle of a block after the preview was renewed (keyboard users keep their place). */
    focusResize(blockId) {
        this.doc?.querySelector(`[data-cayu-block="${blockId}"] .cayu-edit-resize`)?.focus();
    }

    /**
     * An SVG icon of the admin for the iframe — the same drawing in every browser, unlike symbols of a font
     * (🗑 looked different depending on the system).
     */
    _icon(name) {
        const drawn = icon(name, 18);
        return this.doc.importNode(drawn, true);
    }

    /** Handle to drag the component; for the mouse only — keyboard and screen readers use ↑ ↓. */
    _createGrip(element, blockId) {
        const grip = this.doc.createElement('span');
        grip.className = 'cayu-edit-toolbar__grip';
        grip.appendChild(this._icon('grip-vertical'));
        grip.draggable = true;
        grip.title = this.options.label('editor.dragHandle');
        grip.setAttribute('aria-hidden', 'true');
        grip.addEventListener('dragstart', (event) => {
            this.dragId = blockId;
            event.dataTransfer.effectAllowed = 'move';
            event.dataTransfer.setData('text/plain', blockId);
            event.dataTransfer.setDragImage(element, 0, 0);
            element.classList.add('cayu-dragging');
        });
        grip.addEventListener('dragend', () => {
            this.dragId = null;
            element.classList.remove('cayu-dragging');
            this._clearDropMark();
        });
        return grip;
    }

    /**
     * Dropping on the upper half of a component puts the dragged one before it, on the lower half after it.
     * Captured on the document so editable texts never take the drop as text.
     */
    _prepareDrop() {
        const dropTarget = (event) => {
            const target = this.dragId ? event.target.closest?.('[data-cayu-block]') : null;
            if (!target) {
                return null;
            }
            const rect = target.getBoundingClientRect();
            return { target, after: event.clientY > rect.top + rect.height / 2 };
        };
        this.doc.addEventListener('dragover', (event) => {
            const drop = dropTarget(event);
            if (!drop) {
                return;
            }
            event.preventDefault();
            event.dataTransfer.dropEffect = 'move';
            this._clearDropMark();
            drop.target.classList.add(drop.after ? 'cayu-drop-after' : 'cayu-drop-before');
        }, true);
        this.doc.addEventListener('drop', (event) => {
            const drop = dropTarget(event);
            if (!drop) {
                return;
            }
            event.preventDefault();
            event.stopPropagation();
            const dragId = this.dragId;
            const index = this.options.blocks.findIndex(block => block.id === drop.target.dataset.cayuBlock);
            this._clearDropMark();
            this.options.onMove(dragId, index + (drop.after ? 1 : 0));
        }, true);
    }

    _clearDropMark() {
        this.doc.querySelectorAll('.cayu-drop-before, .cayu-drop-after')
            .forEach(element => element.classList.remove('cayu-drop-before', 'cayu-drop-after'));
    }

    _prepareField(element, block, schema) {
        const path = element.dataset.cayuField;
        const field = fieldSchema(schema, path);
        if (field?.kind === FIELD_KIND.MEDIA) {
            this._prepareMedia(element, block, path, field.accept ?? 'image');
            return;
        }
        if (field?.kind === FIELD_KIND.FORM) {
            // placeholder of a form block without form: opens the settings to choose one
            element.setAttribute('role', 'button');
            element.setAttribute('tabindex', '0');
            element.dataset.label = this.options.label('editor.chooseForm');
            element.setAttribute('aria-label', element.dataset.label);
            element.classList.add('cayu-edit-media');
            element.addEventListener('click', () => this.options.onAction('settings', block.id));
            return;
        }
        if (field?.kind === FIELD_KIND.ICON) {
            this._prepareIcon(element, block, path);
            return;
        }
        if (!field || !['text', 'multiline', 'richtext', 'phone', 'email'].includes(field.kind)) {
            return;
        }
        const { view, label } = this.options;
        const fieldName = path.split('.').pop();
        const fieldLabel = label(`fields.${fieldName}`);
        element.setAttribute('contenteditable', field.kind === FIELD_KIND.RICHTEXT ? 'true' : 'plaintext-only');
        element.setAttribute('role', 'textbox');
        element.setAttribute('aria-label', fieldLabel);
        element.setAttribute('spellcheck', 'true');
        if (field.kind !== FIELD_KIND.TEXT) {
            element.setAttribute('aria-multiline', 'true');
        }
        element.dataset.placeholder = fieldLabel;
        element.classList.add('cayu-editable');

        // The easy-language view shows the normal text until it has its own — mark that it is borrowed
        if (readValue(block, schema, path, view) == null && readValue(block, schema, path, view, { fallback: true }) != null) {
            element.classList.add('cayu-borrowed');
            element.title = label('editor.borrowedText');
        }

        const singleLine = ['text', 'phone', 'email'].includes(field.kind);
        element.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' && singleLine) {
                event.preventDefault();
            }
        });
        // Pasting keeps paragraphs, lists, bold, links (and subheadings where allowed) — no Word formatting, no
        // foreign markup; plain texts get plain text
        element.addEventListener('paste', (event) => {
            if (field.kind === FIELD_KIND.RICHTEXT) {
                const headingTag = field.headings ? this._subheadingTag(element) : null;
                pasteRich(this.doc, event, { headingTag });
            } else {
                pastePlain(this.doc, event, singleLine);
            }
        });
        element.addEventListener('input', () => {
            element.classList.remove('cayu-borrowed', 'cayu-missing');
            const value = field.kind === FIELD_KIND.RICHTEXT
                ? element.innerHTML
                : singleLine ? element.innerText.replace(/\n/g, ' ').trim() : element.innerText;
            // a phone number or an e-mail address is only saved once it is one — until then the field says so
            const valid = isValid(field.kind, value);
            element.classList.toggle('cayu-invalid', !valid);
            element.setAttribute('aria-invalid', String(!valid));
            element.title = valid ? '' : label(`editor.invalid.${field.kind}`);
            if (valid) {
                this.options.onChange(block.id, path, value);
            }
        });
        if (field.kind === FIELD_KIND.RICHTEXT) {
            element.addEventListener('focus', () => this._showRichToolbar(element, field));
            // a click elsewhere in the same text: the toolbar comes along
            element.addEventListener('pointerup', (event) => setTimeout(() => this._placeRichToolbar(true, event.clientX)));
            element.addEventListener('blur', () => setTimeout(() => this._hideRichToolbarUnlessFocused(), 150));
            // Ctrl/⌘ + B, I, K
            element.addEventListener('keydown', (event) => {
                const command = shortcut(event);
                if (command) {
                    event.preventDefault();
                    this._format(command);
                }
            });
        }
    }

    /** An icon shown in the page (button, card): a click opens the choice of icons right away. */
    _prepareIcon(element, block, path) {
        // no icon yet (only in the editor): a "+" in its place, shown when the entry is pointed at or in focus
        const empty = !element.querySelector('svg');
        const text = this.options.label(empty ? 'editor.addIcon' : 'editor.changeIcon');
        if (empty) {
            element.classList.add('cayu-edit-icon--empty');
            element.appendChild(this.doc.importNode(icon('plus', 20), true));
        }
        element.title = text;
        element.classList.add('cayu-edit-icon');
        this._actAsButton(element, text, () => this.options.onAction('icon', block.id, path));
    }

    /**
     * Where a link leads (button, link of a card): a 🔗 beside it opens the choice of a page or an address. Where there is
     * no link yet (an empty placeholder) a button adds one.
     */
    _prepareLink(element, block) {
        const path = element.dataset.cayuLink;
        const { label } = this.options;
        const button = this.doc.createElement('button');
        button.type = 'button';
        if (element.tagName === 'A') {
            button.className = 'cayu-edit-link';
            button.setAttribute('aria-label', label('editor.changeLink'));
            button.title = label('editor.changeLink');
            button.appendChild(this.doc.importNode(icon('link', 18), true));
            element.after(button);
        } else {
            button.className = 'cayu-edit-add';
            button.appendChild(this.doc.importNode(icon('link', 18), true));
            button.append(label('editor.addLink'));
            element.appendChild(button);
        }
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('link', block.id, path);
        });
    }

    /**
     * Below a form shown in the page: where its answers go — the form's own recipient or one of its targets — and "Edit
     * form". Only admins choose and edit (the targets and forms are theirs); others see where the answers go, the choice
     * locked (the server checks it, too).
     */
    _prepareFormEdit(place, block) {
        const { label } = this.options;
        const form = (this.options.forms ?? []).find(candidate => candidate.id === place.dataset.cayuFormEdit);
        const targets = form?.targets ?? [];
        const current = block.data?.target ?? '';
        const choice = targets.length > 0 || current;
        if (choice) {
            place.appendChild(this._formTargetChoice(block, form, targets, current));
        }
        if (!this.options.menu) {
            if (!choice) {
                place.remove();
            }
            return;
        }
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-add';
        button.appendChild(this.doc.importNode(icon('pencil', 18), true));
        button.append(label('editor.editForm'));
        place.appendChild(button);
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            this.options.onAction('edit-form', block.id, place.dataset.cayuFormEdit);
        });
    }

    /** "Answers go to: [the form's own ▾ | a target]" — locked for everybody but admins. */
    _formTargetChoice(block, form, targets, current) {
        const { label } = this.options;
        const id = `cayu-form-target-${block.id}`;
        const wrap = this.doc.createElement('span');
        wrap.className = 'cayu-edit-form-target';
        const text = this.doc.createElement('label');
        text.htmlFor = id;
        text.textContent = label('editor.formTarget.label');
        const select = this.doc.createElement('select');
        select.id = id;
        select.className = 'cayu-edit-form-target__select';
        const choices = [['', label('editor.formTarget.own', { recipient: form?.recipientEmail ?? '' })],
            ...targets.map(target => [target.id, target.name])];
        if (current && !targets.some(target => target.id === current)) {
            choices.push([current, label('editor.formTarget.gone')]);
        }
        for (const [value, name] of choices) {
            const option = this.doc.createElement('option');
            option.value = value;
            option.textContent = name;
            option.selected = value === current;
            select.appendChild(option);
        }
        wrap.append(text, select);
        if (!this.options.menu) {
            select.disabled = true;
            const hint = this.doc.createElement('span');
            hint.id = `${id}-hint`;
            hint.className = 'cayu-edit-form-target__hint';
            hint.textContent = label('editor.formTarget.adminOnly');
            select.setAttribute('aria-describedby', hint.id);
            wrap.appendChild(hint);
            return wrap;
        }
        select.addEventListener('click', (event) => event.stopPropagation());
        select.addEventListener('change', () => this.options.onChange(block.id, 'target', select.value || null));
        return wrap;
    }

    /** Images (or the placeholder of an image or video) open the chooser — by click, Enter or Space. */
    _prepareMedia(element, block, path, kind) {
        const { label } = this.options;
        const text = label(element.tagName === 'IMG' ? 'editor.changeImage' : `editor.chooseMedia.${kind}`);
        element.dataset.label = text;
        element.classList.add('cayu-edit-media');
        this._actAsButton(element, text, () => this.options.onAction('media', block.id, path));
    }

    /** The shared toolbar of formatted text (shared/utils/richText.js), shown where the text is being edited. */
    _createRichToolbar() {
        const toolbar = createRichToolbar(this.doc, this.options.label, (command) => this._format(command), { headings: true });
        toolbar.hidden = true;
        // leaving the toolbar (Tab) hides it like leaving the text
        toolbar.addEventListener('focusout', () => setTimeout(() => this._hideRichToolbarUnlessFocused(), 150));
        this.doc.body.appendChild(toolbar);
        this.richToolbar = toolbar;
        this.doc.addEventListener('selectionchange', () => {
            if (!this.richToolbar.hidden) {
                updateToolbar(this.doc, this.richToolbar);
            }
        });
        // a long component scrolled: the toolbar stays at the top of the view
        const follow = () => {
            if (!this.richToolbar.hidden) {
                this._placeRichToolbar(false);
            }
        };
        this.doc.defaultView.addEventListener('scroll', follow, { passive: true });
        // the page moved under the toolbar (a font or an image loaded late, a text grew): it moves along
        const observer = new this.doc.defaultView.ResizeObserver(follow);
        observer.observe(this.doc.body);
        this.doc.fonts?.addEventListener('loadingdone', follow);
    }

    _showRichToolbar(element, field) {
        this.richTarget = element;
        this.richToolbar.hidden = false;
        // subheadings only in long texts (text, text and image)
        this.richToolbar.querySelector('[data-command="heading"]').hidden = !field.headings;
        // new lines become paragraphs (what the server keeps), not divs
        this.doc.execCommand('defaultParagraphSeparator', false, 'p');
        updateToolbar(this.doc, this.richToolbar);
        this._placeRichToolbar(true);
    }

    /**
     * Places the toolbar above the component being edited — never over its text — horizontally where was clicked.
     * When the top of a long component has scrolled away, it stays at the top of the view. The coordinates are
     * computed, so they are the one thing set as style (CSS variables).
     */
    _placeRichToolbar(again, clickX = null) {
        const target = this.richTarget;
        const win = this.doc.defaultView;
        const component = (target.closest('[data-cayu-block]') ?? target).getBoundingClientRect();
        const bar = this.richToolbar.getBoundingClientRect();
        const gap = 8;
        if (again || this._richLeft == null) {
            const selection = this.doc.getSelection();
            const caret = selection.rangeCount && target.contains(selection.anchorNode)
                ? [...selection.getRangeAt(0).getClientRects()].find(rect => rect.height > 0) : null;
            // where was clicked; with the keyboard where the cursor is
            const left = clickX ?? (caret ? caret.left : target.getBoundingClientRect().left + bar.width / 2);
            this._richLeft = Math.max(gap, Math.min(left - bar.width / 2, win.innerWidth - bar.width - gap));
        }
        const top = Math.max(component.top - bar.height - gap, gap);
        this.richToolbar.style.setProperty('--cayu-rich-left', `${this._richLeft + win.scrollX}px`);
        this.richToolbar.style.setProperty('--cayu-rich-top', `${top + win.scrollY}px`);
    }

    _hideRichToolbarUnlessFocused() {
        const active = this.doc.activeElement;
        if (!this.richToolbar.contains(active) && active !== this.richTarget) {
            this.richToolbar.hidden = true;
        }
    }

    /**
     * The level a subheading shows on the website (see SiteTemplateExtensions.subheadings): below the block's own
     * heading h3, otherwise h2 right below the page title.
     */
    _subheadingTag(element) {
        const block = element.closest('[data-cayu-block]') ?? element;
        const blockHeading = [...block.querySelectorAll('h2')].some(heading => !element.contains(heading) && heading.textContent.trim());
        return blockHeading ? 'h3' : 'h2';
    }

    async _format(command) {
        if (this.richTarget) {
            const headingTag = this._subheadingTag(this.richTarget);
            await runCommand(this.doc, this.richTarget, command, (current) => this.options.onLink(current), headingTag);
            updateToolbar(this.doc, this.richToolbar);
        }
    }

    /** Red marks for required texts that are still empty in this view; marks the block if the field is not shown. */
    markMissing(missing) {
        const doc = this.doc;
        if (!doc) {
            return;
        }
        doc.querySelectorAll('.cayu-missing').forEach(element => element.classList.remove('cayu-missing'));
        for (const { blockId, field } of missing ?? []) {
            const block = doc.querySelector(`[data-cayu-block="${CSS.escape(blockId)}"]`);
            const element = block?.querySelector(`[data-cayu-field="${CSS.escape(field)}"]`);
            (element ?? block)?.classList.add('cayu-missing');
        }
    }

    /** Notes on blocks ({ blockId, text }), shown at the top of the block in the preview only. */
    markNotices(notices) {
        const doc = this.doc;
        if (!doc) {
            return;
        }
        doc.querySelectorAll('.cayu-edit-notice').forEach(element => element.remove());
        for (const { blockId, text } of notices ?? []) {
            const block = doc.querySelector(`[data-cayu-block="${CSS.escape(blockId)}"]`);
            if (block) {
                const notice = doc.createElement('p');
                notice.className = 'cayu-edit-notice';
                notice.textContent = text;
                block.querySelector('.cayu-edit-toolbar')?.after(notice);
            }
        }
    }

    scrollTo(blockId) {
        this.doc?.querySelector(`[data-cayu-block="${CSS.escape(blockId)}"]`)?.scrollIntoView({ block: 'center' });
    }

    // ── Shared preparations ──────────────────────────────────────────────────

    /**
     * An element of the website becomes a button of the editor: in the tab order, named by text, and act() on a click,
     * Enter or Space — instead of what the element would do itself (follow a link).
     */
    _actAsButton(element, text, act) {
        element.setAttribute('role', 'button');
        element.setAttribute('tabindex', '0');
        element.setAttribute('aria-label', text);
        const choose = (event) => {
            event.preventDefault();
            event.stopPropagation();
            act();
        };
        element.addEventListener('click', choose);
        element.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                choose(event);
            }
        });
    }

    /** A text typed in one line (title, name, menu entry): Enter adds no line, pasting brings plain text only. */
    _singleLine(element) {
        element.addEventListener('keydown', (event) => {
            if (event.key === 'Enter') {
                event.preventDefault();
            }
        });
        element.addEventListener('paste', (event) => pastePlain(this.doc, event, true));
    }

    /** "+ …" below a list in the page; act() adds the entry. */
    _addButton(place, text, act) {
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-add';
        const plus = icon('plus', 18);
        button.appendChild(this.doc.importNode(plus, true));
        button.append(text);
        place.appendChild(button);
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            act();
        });
    }
}

/** The name as shown — without text only for screen readers (e.g. "with sub pages" after a main menu entry). */
function visibleName(link) {
    const copy = link.cloneNode(true);
    copy.querySelectorAll('.cayu-visually-hidden').forEach(hidden => hidden.remove());
    return copy.textContent.trim();
}

// the same rules as the server (ComponentValidator) — an empty field is allowed (the value is removed)
const PATTERNS = {
    phone: /^\+?[0-9 ()/.-]{3,30}$/,
    email: /^[^@\s]{1,64}@[^@\s]{1,189}\.[^@\s]{2,}$/,
};

function isValid(kind, value) {
    return !PATTERNS[kind] || value === '' || PATTERNS[kind].test(value);
}
