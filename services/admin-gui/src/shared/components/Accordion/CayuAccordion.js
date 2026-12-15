import { icon } from '../../icons.js';

/** Size of the chevron, in pixels (as the arrow of a fold). */
const CHEVRON = 20;

/** Gives every accordion its own id for aria-controls. */
let nextId = 0;

/*
 * A part of a page that opens and closes (taken over from CaYuShop, there from BiteflowPoct's biteflow-accordion).
 *
 * The header is either the attribute title (plain text) or a child with the attribute data-accordion-header — for more than text,
 * e.g. a name with badges. Only text and badges belong there: the header is a button, and a button holds nothing to click.
 * Everything else is the body. While closed the body is inert: it can neither be reached with the keyboard nor read aloud.
 *
 * Attributes: title, open (present = open). Events: cayu-open, cayu-close (when the person opens or closes it).
 *
 * Usage:
 *   <cayu-accordion><span data-accordion-header>Kenan <span class="pf-badge">Admin</span></span>…</cayu-accordion>
 */
class CayuAccordion extends HTMLElement {
    static observedAttributes = ['title', 'open'];

    connectedCallback() {
        this.classList.add('cayu-accordion');
        this._build();
    }

    attributeChangedCallback(name) {
        if (!this.isConnected) {
            return;
        }
        if (name === 'title') {
            this._updateTitle();
        } else {
            this._applyOpen();
        }
    }

    get isOpen() {
        return this.hasAttribute('open');
    }

    open() {
        this.setAttribute('open', '');
    }

    close() {
        this.removeAttribute('open');
    }

    _build() {
        if (this.querySelector(':scope > .cayu-accordion__header')) {
            return;
        }
        nextId += 1;
        const bodyId = `cayu-accordion-${nextId}`;
        const header = document.createElement('button');
        header.type = 'button';
        header.className = 'cayu-accordion__header';
        header.setAttribute('aria-controls', bodyId);
        const title = document.createElement('span');
        title.className = 'cayu-accordion__title';
        const own = this.querySelector(':scope > [data-accordion-header]');
        if (own) {
            title.appendChild(own);
        } else {
            title.textContent = this.getAttribute('title') ?? '';
        }
        const chevron = icon('chevron-down', CHEVRON);
        chevron.classList.add('cayu-accordion__chevron');
        chevron.setAttribute('aria-hidden', 'true');
        header.append(title, chevron);
        header.addEventListener('click', () => this._toggle());

        const body = document.createElement('div');
        body.className = 'cayu-accordion__body';
        body.id = bodyId;
        const inner = document.createElement('div');
        inner.className = 'cayu-accordion__inner';
        while (this.firstChild) {
            inner.appendChild(this.firstChild);
        }
        body.appendChild(inner);
        this.append(header, body);
        this._applyOpen();
    }

    _toggle() {
        if (this.isOpen) {
            this.close();
            this.dispatchEvent(new CustomEvent('cayu-close', { bubbles: true, composed: true }));
        } else {
            this.open();
            this.dispatchEvent(new CustomEvent('cayu-open', { bubbles: true, composed: true }));
        }
    }

    _updateTitle() {
        const title = this.querySelector(':scope > .cayu-accordion__header .cayu-accordion__title');
        if (title && !title.querySelector('[data-accordion-header]')) {
            title.textContent = this.getAttribute('title') ?? '';
        }
    }

    /** Open is a class only — the CSS animates the height and turns the chevron; closed, the body is inert. */
    _applyOpen() {
        this.classList.toggle('cayu-accordion--open', this.isOpen);
        this.querySelector(':scope > .cayu-accordion__header')?.setAttribute('aria-expanded', String(this.isOpen));
        const body = this.querySelector(':scope > .cayu-accordion__body');
        if (body) {
            body.inert = !this.isOpen;
        }
    }
}

customElements.define('cayu-accordion', CayuAccordion);
export default CayuAccordion;
