import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A text field with its label, hint and error (FieldElement).
 *
 * Properties besides those of FieldElement: value, type (text, email, url, tel, number, password, date), maxlength,
 * autocomplete, placeholder, inputmode, min, max (number), pattern, readonly (shown to read and copy, not changed — clearer than disabled).
 * Events: field-change { value } on every key typed; field-commit { value } when the field is left changed (to save only then).
 *
 *   <cayu-input .label="${get('settings.name')}" .hint="${get('settings.nameHint')}" .value="${form.name}" required
 *       maxlength="100" @field-change="${(event) => { form.name = event.detail.value; }}"></cayu-input>
 */
class CayuInput extends FieldElement {
    constructor() {
        super();
        Object.assign(this._props, { value: '', type: 'text', maxlength: null, autocomplete: null, placeholder: null, inputmode: null,
            min: null, max: null, pattern: null, readonly: false });
    }

    static get textAttributes() {
        return ['type', 'maxlength', 'autocomplete', 'placeholder', 'inputmode', 'min', 'max', 'pattern'];
    }

    /** The text field itself, e.g. to put the cursor into it. */
    focus() {
        this.querySelector('input')?.focus();
    }

    view() {
        const p = this._props;
        let size = '';
        if (p.small) {
            size = ' pf-input--small';
        }
        return html`
            ${this.labelPart()}
            ${this.hintPart()}
            <input class="pf-input${size}" id="${this.controlId}" type="${p.type}" .value="${p.value ?? ''}"
                ?required="${p.required}" ?disabled="${p.disabled}" ?readonly="${p.readonly}" maxlength="${p.maxlength ?? nothing}"
                autocomplete="${p.autocomplete ?? nothing}" placeholder="${p.placeholder ?? nothing}" inputmode="${p.inputmode ?? nothing}"
                min="${p.min ?? nothing}" max="${p.max ?? nothing}" pattern="${p.pattern ?? nothing}"
                aria-describedby="${this.describedBy()}" aria-invalid="${p.error ? 'true' : nothing}"
                @input="${(event) => this._typed(event)}" @change="${(event) => this._committed(event)}">
            ${this.errorPart()}`;
    }

    _committed(event) {
        event.stopPropagation();
        this.emitCommit(event.target.value);
    }

    _typed(event) {
        // the event of the input itself stops here: outside there is only field-change (the value, not the element)
        event.stopPropagation();
        this._props.value = event.target.value;
        this.emit(event.target.value);
    }
}

CayuInput.defineProps(['value', 'type', 'maxlength', 'autocomplete', 'placeholder', 'inputmode', 'min', 'max', 'pattern', 'readonly']);
customElements.define('cayu-input', CayuInput);
