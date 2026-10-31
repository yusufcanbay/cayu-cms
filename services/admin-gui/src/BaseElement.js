import { render } from './libs/lit-html.js';
import { listenForLangChanged, get } from './libs/lit-translate.js';

export default class BaseElement extends HTMLElement {
    constructor() {
        super();
        this.state = {};
    }

    connectedCallback() {
        this._removeLangListener = listenForLangChanged(() => this.triggerViewUpdate());
        this.triggerViewUpdate();
    }

    disconnectedCallback() {
        this._removeLangListener?.();
    }

    triggerViewUpdate() {
        try {
            render(this.view(), this);
            this.afterViewUpdate?.();
        } catch (err) {
            console.error(`[${this.tagName}] render error:`, err);
            this.innerHTML = `<div class="pf-banner pf-banner--error">${get('common.error') ?? 'Error'}: ${err?.message ?? 'unknown'}</div>`;
        }
    }

    /** Takes over the changes into the state and draws again. */
    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    view() {}
    afterViewUpdate() {}
}