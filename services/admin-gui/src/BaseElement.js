import { render } from './libs/lit-html.js';
import { listenForLangChanged, get } from './libs/lit-translate.js';
import store from './store/Store.js';

/** Where lit-html keeps what it drew into an element. */
const LIT_PARTS = '_$litPart$';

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
            const drawn = this.view();
            this._startAfresh();
            render(drawn, this);
            this.afterViewUpdate?.();
        } catch (err) {
            console.error(`[${this.tagName}] render error:`, err);
            this._showMistake(err);
        }
    }

    /** In place of the page: as text, whatever the message holds. */
    _showMistake(err) {
        const banner = document.createElement('div');
        banner.className = 'pf-banner pf-banner--error';
        banner.textContent = `${get('common.error') ?? 'Error'}: ${err?.message ?? 'unknown'}`;
        this.replaceChildren(banner);
        this._broken = true;
    }

    /** After a mistake: lit still knows the parts that were there before and would change those, unseen — it has to forget them. */
    _startAfresh() {
        if (this._broken) {
            this._broken = false;
            this.replaceChildren();
            delete this[LIT_PARTS];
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
