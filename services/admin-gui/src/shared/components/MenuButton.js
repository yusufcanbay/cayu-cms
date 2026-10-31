import { render } from '../../libs/lit-html.js';

/*
 * Base for small top-bar menus (button + list below it): opening, closing on outside
 * click / Escape. Subclasses implement view(open) and call this.toggle(e) / this.close().
 */
export default class MenuButton extends HTMLElement {
    constructor() {
        super();
        this.open = false;
        this._handleOutsideClick = (event) => { if (!this.contains(event.target)) { this.close(); } };
        this._handleKeydown = (event) => { if (event.key === 'Escape') { this.close(); } };
    }

    connectedCallback() {
        this.update();
    }

    disconnectedCallback() {
        this._removeListeners();
    }

    toggle(event) {
        event.stopPropagation();
        if (this.open) {
            this.close();
            return;
        }
        this.open = true;
        this.update();
        setTimeout(() => {
            document.addEventListener('click', this._handleOutsideClick);
            document.addEventListener('keydown', this._handleKeydown);
        }, 0);
    }

    close() {
        this.open = false;
        this._removeListeners();
        this.update();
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
