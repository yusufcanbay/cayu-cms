import { render } from './libs/lit-html.js';
import { listenForLangChanged, get } from './libs/lit-translate.js';
import store from './store/Store.js';

/**
 * Base of all pages and components: draws view() into the element again when the language or the state changes.
 *
 * Two ways to hold the state, until every domain is moved to the store (project_md/admin-gui-umbau.md):
 * - store: the element overrides extractState(state) and gets its part of the store as this.state on every change.
 * - own: the element keeps this.state itself and changes it with _set(changes).
 */
export default class BaseElement extends HTMLElement {
    constructor() {
        super();
        this.state = {};
    }

    connectedCallback() {
        this._removeLangListener = listenForLangChanged(() => this.triggerViewUpdate());
        // only elements reading the store follow it: the others would draw again on every change for nothing
        if (this._usesStore()) {
            this._unsubscribe = store.subscribe(() => this._scheduleUpdate());
        }
        this.triggerViewUpdate();
    }

    disconnectedCallback() {
        this._removeLangListener?.();
        this._unsubscribe?.();
    }

    /**
     * Draws again once after the store changed, not at once: an element put into the page while another one draws may
     * change the store right then (it starts loading) — drawing at once would draw the other one again inside its own
     * drawing. Several changes in a row also draw only once.
     */
    _scheduleUpdate() {
        if (this._updatePending) {
            return;
        }
        this._updatePending = true;
        queueMicrotask(() => {
            this._updatePending = false;
            if (this.isConnected) {
                this.triggerViewUpdate();
            }
        });
    }

    triggerViewUpdate() {
        try {
            if (this._usesStore()) {
                this.state = this.extractState(store.getState());
            }
            render(this.view(), this);
            this.afterViewUpdate?.();
        } catch (err) {
            console.error(`[${this.tagName}] render error:`, err);
            this.innerHTML = `<div class="pf-banner pf-banner--error">${get('common.error') ?? 'Error'}: ${err?.message ?? 'unknown'}</div>`;
        }
    }

    /** Elements reading the store override this and return their part of it, e.g. state => state.audit. */
    extractState(state) {
        return state;
    }

    _usesStore() {
        return this.extractState !== BaseElement.prototype.extractState;
    }

    /** Takes over the changes into the own state and draws again (elements not reading the store). */
    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    view() {}
    afterViewUpdate() {}
}
