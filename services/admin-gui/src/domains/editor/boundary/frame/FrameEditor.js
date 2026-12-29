import { icon } from '../../../../shared/icons.js';
import { componentName } from '../../entity/ComponentName.js';
import { pastePlain } from '../../../../shared/utils/richText.js';
import { pageParts } from './FramePage.js';
import { menuParts } from './FrameMenu.js';
import { entryParts } from './FrameEntries.js';
import { fieldParts } from './FrameFields.js';
import { richToolbarParts } from './RichToolbar.js';
import { footerParts } from './FrameFooter.js';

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
     * @param {object} options { schemas, blocks, footerBlocks, menu (an admin: footer, menu and website editable), view, missing, notices,
     *     label(key, values), onChange, onAction, onMove, onLink }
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

        const groups = this._blockGroups(doc);
        groups.page.forEach((element, index) => this._prepareBlock(element, index, groups.page.length));
        this._prepareFooter(doc, groups.footer);
        this._preparePosts(doc);
        this._preparePageFields(doc);
        this._preparePageDate(doc);
        this._prepareSite(doc);
        this._prepareMenu(doc);
        FrameEditor.typeableInLinks(doc);
        this._prepareDrop();
        this._createRichToolbar();
        this.markMissing(this.options.missing);
        this.markNotices(this.options.notices);
    }

    /**
     * Texts typed inside a link (the name of the website, the names of menu entries, the label of a button): Firefox takes a click into a
     * link as the start of dragging it and puts the cursor at the beginning, wherever one clicked — not draggable, the cursor lands there.
     */
    static typeableInLinks(doc) {
        doc.querySelectorAll('a [contenteditable], a[contenteditable]').forEach((element) => {
            element.closest('a').draggable = false;
        });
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

    _prepareBlock(element, index, count) {
        const { schemas, label } = this.options;
        const blockId = element.dataset.cayuBlock;
        const type = element.dataset.cayuType;
        const schema = schemas[type];
        const name = schema ? componentName(schema, label, document.documentElement.lang) : label('editor.unknownComponent');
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
            ...this._moves(element, index, count),
            ['settings', 'settings', Boolean(schema)],
            ['insert', 'plus', true],
            ['delete', 'trash', true],
        // no ⚙ when the panel would be empty: everything of some blocks (opening hours) is edited in the page
        ].filter(([action]) => action !== 'settings' || !schema || (this.options.hasPanel?.(blockId) ?? true));
        for (const [action, iconName, enabled, says = action] of actions) {
            const button = this.doc.createElement('button');
            button.type = 'button';
            button.className = `cayu-edit-toolbar__button cayu-edit-toolbar__button--${action}`;
            button.appendChild(this._icon(iconName));
            button.disabled = !enabled;
            button.setAttribute('aria-label', label(`editor.action.${says}`, { name }));
            button.title = label(`editor.action.${says}`, { name });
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
        const block = this._blocksOf(element).find(candidate => candidate.id === blockId);
        element.querySelectorAll('[data-cayu-field]').forEach(field => this._prepareField(field, block, schema));
        element.querySelectorAll('[data-cayu-resize]').forEach(target => this._prepareResize(element, target, block, schema));
        element.querySelectorAll('[data-cayu-crop]').forEach(image => this._prepareCrop(image, block, schema));
        element.querySelectorAll('[data-cayu-rating]').forEach(stars => this._prepareRating(stars, block));
        element.querySelectorAll('[data-cayu-link]').forEach(link => this._prepareLink(link, block));
        element.querySelectorAll('[data-cayu-form-edit]').forEach(place => this._prepareFormEdit(place, block));
        element.querySelectorAll('[data-cayu-item]').forEach(item => this._prepareItem(item, block));
        element.querySelectorAll('[data-cayu-item-add]').forEach(place => this._prepareItemAdd(place, block));
        element.querySelectorAll('[data-cayu-event]').forEach(item => this._prepareOwned(item, block, 'event', item.dataset.cayuEvent));
        element.querySelectorAll('[data-cayu-pinboard-note]').forEach(item => this._prepareOwned(item, block, 'pinboard-note', item.dataset.cayuPinboardNote));
        element.querySelectorAll('[data-cayu-pinboard-note]').forEach(item => this._prepareNoteRemove(item, block));
        element.querySelectorAll('[data-cayu-pinboard-note-add]').forEach(place => this._prepareOwnedAdd(place, block, 'pinboard-note-add', 'editor.item.add.pinboard'));
        element.querySelectorAll('[data-cayu-event-add]').forEach(place => this._prepareOwnedAdd(place, block, 'event-add', 'editor.item.add.calendar'));
        const entries = [...element.querySelectorAll('[data-cayu-entry]')];
        entries.forEach((entry, index) => this._prepareEntry(entry, block, index, entries.length));
        element.querySelectorAll('[data-cayu-entry-add]').forEach(place => this._prepareEntryAdd(place, block));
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
            this.dragFooter = element.hasAttribute('data-cayu-footer');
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
     * Captured on the document so editable texts never take the drop as text. A block of the footer stays in the footer, one of the page in the page.
     */
    _prepareDrop() {
        const dropTarget = (event) => {
            const target = this.dragId ? event.target.closest?.('[data-cayu-block]') : null;
            if (!target || target.hasAttribute('data-cayu-footer') !== this.dragFooter) {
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
            const index = this._blocksOf(drop.target).findIndex(block => block.id === drop.target.dataset.cayuBlock);
            this._clearDropMark();
            this.options.onMove(dragId, index + (drop.after ? 1 : 0));
        }, true);
    }

    _clearDropMark() {
        this.doc.querySelectorAll('.cayu-drop-before, .cayu-drop-after')
            .forEach(element => element.classList.remove('cayu-drop-before', 'cayu-drop-after'));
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
    _addButton(place, text, act, iconName = 'plus') {
        const button = this.doc.createElement('button');
        button.type = 'button';
        button.className = 'cayu-edit-add';
        const drawn = icon(iconName, 18);
        button.appendChild(this.doc.importNode(drawn, true));
        button.append(text);
        place.appendChild(button);
        button.addEventListener('click', (event) => {
            event.preventDefault();
            event.stopPropagation();
            act();
        });
    }
}

// the parts of the editor by topic, each in its own file: methods of this class
Object.assign(FrameEditor.prototype, pageParts, menuParts, entryParts, fieldParts, richToolbarParts, footerParts);
