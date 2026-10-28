import { html, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { icon } from '../icons.js';

/** How long a success message stays — longer while the pointer or the keyboard is on it. */
const SHOWN_FOR = 5000;

/**
 * Success message of a page: <cayu-notice .message="${message}">. Read out at once (it is the live region itself),
 * closed with its ✕ or gone by itself after a few seconds — but not while the pointer rests on it or the focus is in it,
 * so nobody loses it while reading or on the way to the ✕ (WCAG 2.2.1). A new message shows it again.
 */
class Notice extends HTMLElement {
    constructor() {
        super();
        this._message = null;
        this._held = new Set();
        this._timer = null;
    }

    connectedCallback() {
        this.setAttribute('role', 'status');
        this.addEventListener('pointerenter', () => this._hold('pointer'));
        this.addEventListener('pointerleave', () => this._release('pointer'));
        this.addEventListener('focusin', () => this._hold('focus'));
        this.addEventListener('focusout', () => this._release('focus'));
        this._draw();
    }

    disconnectedCallback() {
        clearTimeout(this._timer);
    }

    get message() {
        return this._message;
    }

    set message(text) {
        this._message = text || null;
        this._held.clear();
        this._draw();
        this._wait();
    }

    _wait() {
        clearTimeout(this._timer);
        if (this._message && this._held.size === 0) {
            this._timer = setTimeout(() => this._close(), SHOWN_FOR);
        }
    }

    _hold(reason) {
        this._held.add(reason);
        clearTimeout(this._timer);
    }

    _release(reason) {
        this._held.delete(reason);
        this._wait();
    }

    _close() {
        clearTimeout(this._timer);
        // the focus was on the ✕: it goes back to the page instead of being lost
        const hadFocus = this.contains(document.activeElement);
        this._message = null;
        this._held.clear();
        this._draw();
        const heading = hadFocus ? document.querySelector('main h1') : null;
        if (heading) {
            heading.setAttribute('tabindex', '-1');
            heading.focus();
        }
    }

    _draw() {
        render(this._message ? html`
            <div class="pf-banner pf-banner--success pf-banner--action cayu-notice">
                <span class="pf-banner__text">${this._message}</span>
                <button type="button" class="cayu-notice__close" aria-label="${get('common.closeMessage')}"
                    title="${get('common.closeMessage')}" @click="${() => this._close()}">${icon('x', 18)}</button>
            </div>` : '', this);
    }
}

customElements.define('cayu-notice', Notice);
