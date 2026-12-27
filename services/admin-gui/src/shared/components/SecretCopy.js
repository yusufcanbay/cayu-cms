import { html, nothing, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { errorBanner } from './PageParts.js';

let nextId = 0;

/**
 * <cayu-secret-copy>: a secret or address to hand on (the key that signs a webhook, an invitation link) — read-only,
 * with a button that copies it and, if wanted, one that makes a new one. Light DOM. Where the browser does not let it copy (e.g. a
 * server at home without HTTPS), it says so and selects the text to copy by hand.
 *
 * Properties: label, hint, value, copyLabel, renewLabel (no button without it), busy (the renew button waits).
 * Attribute control-id: the id of the field (else one of its own).
 * Events: copied (once it is on the clipboard), renew (bubble) — what to say and to do is the page's.
 */
class SecretCopy extends HTMLElement {
    constructor() {
        super();
        this._props = { label: '', hint: '', value: '', copyLabel: '', renewLabel: null, busy: false };
        this._id = `cayu-secret-${++nextId}`;
        this._byHand = false;
    }

    connectedCallback() {
        this._id = this.getAttribute('control-id') ?? this._id;
        this.classList.add('pf-field');
        this._render();
    }

    async _copy() {
        this._byHand = false;
        try {
            // without HTTPS the browser has no clipboard at all: then this throws as well
            await navigator.clipboard.writeText(this._props.value);
        } catch {
            // the browser does not allow it: the text is marked, to be copied by hand
            this._byHand = true;
            this._render();
            const input = this.querySelector('input');
            input.focus();
            input.select();
            return;
        }
        this._render();
        this.dispatchEvent(new CustomEvent('copied', { bubbles: true }));
    }

    _render() {
        if (!this.isConnected) {
            return;
        }
        const { label, hint, value, copyLabel, renewLabel, busy } = this._props;
        const hintId = `${this._id}-hint`;
        render(html`
            <label class="pf-field__label" for="${this._id}">${label}</label>
            <input id="${this._id}" class="pf-input cayu-form-delivery__secret" readonly .value="${value ?? ''}"
                aria-describedby="${hint ? hintId : nothing}">
            ${hint ? html`<span class="pf-hint pf-hint--small" id="${hintId}">${hint}</span>` : ''}
            ${this._byHand ? errorBanner(get('common.copyByHand')) : ''}
            <div class="cayu-form-delivery__actions">
                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._copy()}">${copyLabel}</button>
                ${renewLabel ? html`
                    <button type="button" class="pf-btn pf-btn--text pf-btn--small" ?disabled="${busy}"
                        @click="${() => this.dispatchEvent(new CustomEvent('renew', { bubbles: true }))}">${renewLabel}</button>` : ''}
            </div>`, this);
    }
}

['label', 'hint', 'value', 'copyLabel', 'renewLabel', 'busy'].forEach((name) => {
    Object.defineProperty(SecretCopy.prototype, name, {
        get() {
            return this._props[name];
        },
        set(value) {
            this._props[name] = value;
            this._render();
        },
    });
});

customElements.define('cayu-secret-copy', SecretCopy);
