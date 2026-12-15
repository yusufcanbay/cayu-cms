import { besideNeighbour } from '../../entity/FooterEdit.js';

/*
 * The footer of every page in the preview (ticket #45): its blocks carry data-cayu-footer next to data-cayu-block.
 * Only an admin edits it (options.menu); everyone else sees it as on the website — without the places the editor adds.
 * Methods of FrameEditor (see FrameEditor.js).
 */

/** What the server adds only for the editor: the place for a new block, "+ …" below a list, the place for an image. */
const EDITOR_ONLY = '[data-cayu-item-add], .cayu-edit-image-placeholder';

export const footerParts = {

    /** The blocks of the page and those of the footer: each group is moved within itself. */
    _blockGroups(doc) {
        const all = [...doc.querySelectorAll('[data-cayu-block]')];
        return { page: all.filter(element => !element.hasAttribute('data-cayu-footer')), footer: all.filter(element => element.hasAttribute('data-cayu-footer')) };
    },

    /** The blocks of the group an element of the preview belongs to (page or footer). */
    _blocksOf(element) {
        return element.hasAttribute('data-cayu-footer') ? this.options.footerBlocks() : this.options.blocks();
    },

    /** The footer for an admin: its blocks editable, below them the places to add one and to choose the legal pages. */
    _prepareFooter(doc, footer) {
        if (!this.options.menu) {
            this._footerAsOnWebsite(doc, footer);
            return;
        }
        // decided before the toolbars are added: the columns as the preview lays them out now
        const tops = footer.map(element => element.getBoundingClientRect().top);
        this.footerBeside = new Set(footer.filter((element, index) => besideNeighbour(tops, index)));
        footer.forEach((element, index) => this._prepareBlock(element, index, footer.length));
        const { label } = this.options;
        this._footerTitle(doc, label('editor.footer.panelTitle'));
        doc.querySelectorAll('[data-cayu-footer-add]').forEach((place) => {
            place.classList.add('cayu-edit-footer-add');
            this._addButton(place, label('editor.footer.add'), () => this.options.onAction('footer-insert'));
            this._addButton(place, label('editor.footer.settings'), () => this.options.onAction('footer-settings'), 'settings');
        });
        // a click on the footer beside its blocks opens what belongs to the footer as a whole
        doc.querySelector('footer')?.addEventListener('click', (event) => {
            if (!event.target.closest('[data-cayu-block], button, a, [contenteditable]')) {
                this.options.onAction('footer-settings');
            }
        });
    },

    /**
     * The buttons that move a block: within the page up and down; within the footer left and right for a column beside another (a full-width
     * row, or columns one below the other on a narrow preview: up and down). Each: action, icon, whether it can, the text it says.
     */
    _moves(element, index, count) {
        const first = index > 0;
        const last = index < count - 1;
        if (element.hasAttribute('data-cayu-footer') && this.footerBeside?.has(element)) {
            return [['up', 'arrow-left', first, 'left'], ['down', 'arrow-right', last, 'right']];
        }
        return [['up', 'arrow-up', first], ['down', 'arrow-down', last]];
    },

    /** Once above the footer, not in every toolbar (there it broke after each word in a narrow column): it applies to every page. */
    _footerTitle(doc, text) {
        // its own row above the columns, in a container of the theme: as wide as the columns and aligned with them
        const footer = doc.querySelector('footer');
        if (!footer || footer.querySelector('.cayu-edit-footer-title')) {
            return;
        }
        const row = doc.createElement('div');
        row.className = 'cayu-container';
        const title = doc.createElement('p');
        title.className = 'cayu-edit-footer-title';
        title.appendChild(this._icon('info-circle'));
        title.append(text);
        row.appendChild(title);
        footer.prepend(row);
    },

    /** The footer for anyone else: nothing to edit, and the empty places only the editor needs are gone. */
    _footerAsOnWebsite(doc, footer) {
        doc.querySelectorAll('[data-cayu-footer-add]').forEach(place => place.remove());
        footer.forEach((element) => {
            element.querySelectorAll(EDITOR_ONLY).forEach(place => place.remove());
            // a block not filled yet (a button without text) is not shown on the website either
            if (!element.textContent.trim() && !element.querySelector('img')) {
                element.remove();
            }
        });
    },
};
