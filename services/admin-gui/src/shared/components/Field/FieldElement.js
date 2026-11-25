import { html, nothing, render } from '../../../libs/lit-html.js';

let nextId = 0;

/**
 * Base of the form fields (cayu-input, cayu-select, cayu-checkbox): one field with its label, a hint and an error,
 * tied to the control for screen readers (label for, aria-describedby, aria-invalid). Light DOM, so the control
 * takes part in the form around it (required, maxlength, submit) and the classes of the design system apply.
 *
 * Properties: label, hint, error (text or null), required, disabled, small (dense lists and dialogs).
 * Event: field-change, detail { value } (bubbles) — the subclass says when.
 */
export default class FieldElement extends HTMLElement {
    constructor() {
        super();
        this._props = { label: '', hint: '', error: null, required: false, disabled: false, small: false };
        // the control gets its id from the attribute "control-id" (e.g. kept from before), else one of its own
        this._id = `cayu-field-${++nextId}`;
    }

    /** Defines a property for each name: setting it draws the field again. */
    static defineProps(names) {
        names.forEach((name) => {
            Object.defineProperty(this.prototype, name, {
                get() {
                    return this._props[name];
                },
                set(value) {
                    this._props[name] = value;
                    this._render();
                },
            });
        });
    }

    /** Attributes written as text in a template (maxlength="100") that count like the property; subclasses add theirs. */
    static get textAttributes() {
        return [];
    }

    connectedCallback() {
        // plain attributes in the template (required, small) count like the properties
        ['required', 'disabled', 'small'].filter((name) => this.hasAttribute(name)).forEach((name) => { this._props[name] = true; });
        this.constructor.textAttributes.filter((name) => this.hasAttribute(name)).forEach((name) => { this._props[name] = this.getAttribute(name); });
        this.classList.add('pf-field');
        this._id = this.getAttribute('control-id') ?? this._id;
        this._render();
    }

    get controlId() {
        return this._id;
    }

    /** The ids the control is described by: a text outside the field (attribute describedby), the hint and the error, each only when shown. */
    describedBy() {
        const ids = [];
        if (this.hasAttribute('describedby')) {
            ids.push(this.getAttribute('describedby'));
        }
        if (this._props.hint) {
            ids.push(`${this._id}-hint`);
        }
        if (this._props.error) {
            ids.push(`${this._id}-error`);
        }
        if (ids.length === 0) {
            return nothing;
        }
        return ids.join(' ');
    }

    /** No star at required fields: the admin marks none today (the browser says what is missing when saving). */
    labelPart() {
        return html`<label class="pf-field__label" for="${this._id}">${this._props.label}</label>`;
    }

    hintPart() {
        if (!this._props.hint) {
            return nothing;
        }
        let small = '';
        if (this._props.small) {
            small = ' pf-hint--small';
        }
        return html`<span class="pf-hint${small}" id="${this._id}-hint">${this._props.hint}</span>`;
    }

    errorPart() {
        if (!this._props.error) {
            return nothing;
        }
        return html`<span class="pf-field__error" id="${this._id}-error">${this._props.error}</span>`;
    }

    emit(value) {
        this.dispatchEvent(new CustomEvent('field-change', { detail: { value }, bubbles: true }));
    }

    /** The field left with a changed value (text fields): for what is saved only then, not on every key. */
    emitCommit(value) {
        this.dispatchEvent(new CustomEvent('field-commit', { detail: { value }, bubbles: true }));
    }

    _render() {
        if (!this.isConnected) {
            return;
        }
        this.classList.toggle('pf-field--error', Boolean(this._props.error));
        render(this.view(), this);
    }

    view() {
        return nothing;
    }
}

FieldElement.defineProps(['label', 'hint', 'error', 'required', 'disabled', 'small']);
