import { render } from '../../libs/lit-html.js';

/** Where each key leads from the entry at index, of count entries: the arrows go round and round. */
const MOVES = {
    ArrowDown: (index, count) => (index + 1) % count,
    ArrowUp: (index, count) => (index - 1 + count) % count,
    Home: () => 0,
    End: (index, count) => count - 1,
};

/*
 * Base for small top-bar menus (button + list below it): opening, closing on outside click / Escape / Tab, arrows through the entries
 * (what role="menu" promises, WAI-ARIA menu button). Subclasses implement view(open) with the button .pf-menu-trigger and entries of a
 * role menuitem…, and call this.toggle() from the button and this.close() after a choice.
 */
export default class MenuButton extends HTMLElement {
    constructor() {
        super();
        this.open = false;
        this._handleOutsideClick = (event) => { if (!this.contains(event.target)) { this._hide(); } };
        this._handleKeydown = (event) => this._onKey(event);
    }

    connectedCallback() {
        this.update();
    }

    disconnectedCallback() {
        this._removeListeners();
    }

    toggle() {
        if (this.open) {
            this.close();
            return;
        }
        this.open = true;
        this.update();
        document.addEventListener('click', this._handleOutsideClick);
        document.addEventListener('keydown', this._handleKeydown);
        (this.querySelector('[role^="menuitem"][aria-checked="true"]') ?? this._entries()[0])?.focus();
    }

    /** Closed by the person: the entry with the focus is gone, so it goes back to the button. */
    close() {
        this._hide();
        this.querySelector('.pf-menu-trigger')?.focus();
    }

    /** Closed because something else was clicked: the focus stays there. */
    _hide() {
        this.open = false;
        this._removeListeners();
        this.update();
    }

    _entries() {
        return [...this.querySelectorAll('[role^="menuitem"]')];
    }

    _onKey(event) {
        // Tab goes on from the button to what comes after it
        if (event.key === 'Escape' || event.key === 'Tab') {
            this.close();
            return;
        }
        const move = MOVES[event.key];
        if (move) {
            event.preventDefault();
            const entries = this._entries();
            entries[move(entries.indexOf(document.activeElement), entries.length)]?.focus();
        }
    }

    update() {
        render(this.view(this.open), this);
    }

    view() { return null; }

    _removeListeners() {
        document.removeEventListener('click', this._handleOutsideClick);
        document.removeEventListener('keydown', this._handleKeydown);
    }
}
